package data_access;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.LocalDate;
import java.util.Locale;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import entity.Community;
import use_case.nearby_fires.WindDataAccessInterface;
import use_case.shared.DataUnavailableException;

/**
 * Wind direction from Open-Meteo (no key needed). Owner: Hamza.
 * Deliberately separate from Lucas's weather class so the stories stay independent.
 *
 * <p>Recent days (and the coming days) come from the forecast API; older days from the historical
 * archive, which lags a few days behind. The dominant direction of a day is the speed-weighted
 * average of its 24 hourly directions.</p>
 */
public class WindDataAccessObject implements WindDataAccessInterface {

    /** Forecast service (recent and coming days). */
    public static final String FORECAST_URL = "https://api.open-meteo.com/v1/forecast";
    /** Historical service (older days). */
    public static final String ARCHIVE_URL = "https://archive-api.open-meteo.com/v1/archive";

    private static final int RECENT_DAYS = 7;
    private static final int HTTP_OK = 200;
    private static final Duration TIMEOUT = Duration.ofSeconds(15);
    /** Calm hours still count a little, so a windless day does not give a zero vector. */
    private static final double MIN_WEIGHT = 0.1;
    private static final double FULL_TURN_DEG = 360;

    private final HttpClient client;
    private final String forecastUrl;
    private final String archiveUrl;

    /** Creates a wind source that uses the real Open-Meteo services. */
    public WindDataAccessObject() {
        this(HttpClient.newBuilder().connectTimeout(TIMEOUT).build(), FORECAST_URL, ARCHIVE_URL);
    }

    /**
     * Creates a wind source for any servers with the same API, e.g. a local test server.
     *
     * @param client      the HTTP client
     * @param forecastUrl the forecast endpoint
     * @param archiveUrl  the historical endpoint
     */
    public WindDataAccessObject(HttpClient client, String forecastUrl, String archiveUrl) {
        this.client = client;
        this.forecastUrl = forecastUrl;
        this.archiveUrl = archiveUrl;
    }

    @Override
    public double getWindFromDegrees(Community community, LocalDate day) {
        final boolean old = day.isBefore(LocalDate.now().minusDays(RECENT_DAYS));
        final String url = (old ? archiveUrl : forecastUrl)
            + String.format(Locale.ROOT, "?latitude=%.4f&longitude=%.4f", community.latitude(),
            community.longitude())
            + "&hourly=wind_direction_10m,wind_speed_10m&timezone=UTC&start_date=" + day
            + "&end_date=" + day;
        final HttpRequest request = HttpRequest.newBuilder(URI.create(url)).timeout(TIMEOUT).GET().build();
        try {
            final HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != HTTP_OK) {
                throw new DataUnavailableException("wind service returned HTTP " + response.statusCode());
            }
            return parseDominantDirection(response.body());
        } catch (IOException ex) {
            throw new DataUnavailableException("cannot reach the wind service", ex);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new DataUnavailableException("the wind request was interrupted", ex);
        }
    }

    /**
     * Averages the hourly wind directions of a response, weighting each hour by its speed.
     *
     * @param json the Open-Meteo response body
     * @return degrees the wind blows FROM, 0 (inclusive) to 360 (exclusive)
     * @throws DataUnavailableException if the response has no usable hourly wind
     */
    public static double parseDominantDirection(String json) {
        try {
            final JSONObject hourly = new JSONObject(json).getJSONObject("hourly");
            final JSONArray directions = hourly.getJSONArray("wind_direction_10m");
            final JSONArray speeds = hourly.optJSONArray("wind_speed_10m");
            double east = 0;
            double north = 0;
            int used = 0;
            for (int i = 0; i < directions.length(); i++) {
                final double direction = directions.optDouble(i);
                if (Double.isNaN(direction)) {
                    continue;
                }
                final double speed = speeds == null ? Double.NaN : speeds.optDouble(i);
                final double weight = Double.isNaN(speed) ? MIN_WEIGHT : Math.max(speed, MIN_WEIGHT);
                east += weight * Math.sin(Math.toRadians(direction));
                north += weight * Math.cos(Math.toRadians(direction));
                used++;
            }
            if (used == 0) {
                throw new DataUnavailableException("the wind service had no wind data for that day");
            }
            final double degrees = Math.toDegrees(Math.atan2(east, north));
            return (degrees + FULL_TURN_DEG) % FULL_TURN_DEG;
        } catch (JSONException ex) {
            throw new DataUnavailableException("the wind service sent an unexpected response", ex);
        }
    }
}
