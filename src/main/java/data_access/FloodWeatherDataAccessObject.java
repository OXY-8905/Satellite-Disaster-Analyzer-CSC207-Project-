package data_access;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import entity.Community;
import entity.WeatherOutlook;
import use_case.flood_risk.FloodWeatherDataAccessInterface;
import use_case.shared.DataUnavailableException;

/**
 * Rain, snow and temperature from Open-Meteo (no key needed). Owner: Lucas.
 *
 * <p>Weeks that are already over come from the historical archive; a week that reaches today or
 * later comes from the forecast service, which also keeps the past few months. Days are in the
 * community's own time zone.</p>
 */
public class FloodWeatherDataAccessObject implements FloodWeatherDataAccessInterface {

    /** Forecast service (the past few months and the coming two weeks). */
    public static final String FORECAST_URL = "https://api.open-meteo.com/v1/forecast";
    /** Historical service (1940 to today). */
    public static final String ARCHIVE_URL = "https://archive-api.open-meteo.com/v1/archive";
    /** Days of weather before the as-of date, so the snowmelt rule can see recent snow. */
    public static final int PAST_DAYS = 30;

    private static final String DAILY = "precipitation_sum,snowfall_sum,temperature_2m_max";
    private static final int HTTP_OK = 200;
    private static final Duration TIMEOUT = Duration.ofSeconds(30);

    private final HttpClient client;
    private final String forecastUrl;
    private final String archiveUrl;
    private final Clock clock;

    /** Creates a weather source that uses the real Open-Meteo services. */
    public FloodWeatherDataAccessObject() {
        this(HttpClient.newBuilder().connectTimeout(TIMEOUT).build(), FORECAST_URL, ARCHIVE_URL,
                Clock.systemDefaultZone());
    }

    /**
     * Creates a weather source for any servers with the same API, e.g. a local test server.
     *
     * @param client      the HTTP client
     * @param forecastUrl the forecast endpoint
     * @param archiveUrl  the historical endpoint
     * @param clock       gives today's date, to choose between the two
     */
    public FloodWeatherDataAccessObject(HttpClient client, String forecastUrl, String archiveUrl, Clock clock) {
        this.client = client;
        this.forecastUrl = forecastUrl;
        this.archiveUrl = archiveUrl;
        this.clock = clock;
    }

    @Override
    public WeatherOutlook getWeather(Community community, LocalDate from, int days) {
        final LocalDate start = from.minusDays(PAST_DAYS);
        final LocalDate end = from.plusDays(days - 1L);
        final boolean over = end.isBefore(LocalDate.now(clock));
        final String url = (over ? archiveUrl : forecastUrl)
                + String.format(Locale.ROOT, "?latitude=%.4f&longitude=%.4f", community.latitude(),
                community.longitude())
                + "&daily=" + DAILY + "&timezone=auto&start_date=" + start + "&end_date=" + end;
        return parseOutlook(get(url));
    }

    /**
     * Reads daily rain, snowfall and high temperature from an Open-Meteo response.
     * Days without a value become NaN.
     *
     * @param json the response body
     * @return the outlook
     * @throws DataUnavailableException if the response has no usable daily weather
     */
    public static WeatherOutlook parseOutlook(String json) {
        try {
            final JSONObject daily = new JSONObject(json).getJSONObject("daily");
            return new WeatherOutlook(LocalDate.parse(daily.getJSONArray("time").getString(0)),
                    values(daily, "precipitation_sum"), values(daily, "snowfall_sum"),
                    values(daily, "temperature_2m_max"));
        } catch (JSONException | DateTimeException | IllegalArgumentException ex) {
            throw new DataUnavailableException("the weather service sent an unexpected response", ex);
        }
    }

    private static List<Double> values(JSONObject daily, String name) {
        final JSONArray array = daily.getJSONArray(name);
        final List<Double> values = new ArrayList<>();
        for (int i = 0; i < array.length(); i++) {
            values.add(array.optDouble(i));
        }
        return values;
    }

    private String get(String url) {
        final HttpRequest request = HttpRequest.newBuilder(URI.create(url)).timeout(TIMEOUT).GET().build();
        try {
            final HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != HTTP_OK) {
                throw new DataUnavailableException("the weather service returned HTTP " + response.statusCode());
            }
            return response.body();
        } catch (IOException ex) {
            throw new DataUnavailableException("cannot reach the weather service", ex);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new DataUnavailableException("the weather request was interrupted", ex);
        }
    }
}
