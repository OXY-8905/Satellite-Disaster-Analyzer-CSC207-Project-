package data_access;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import entity.Community;
import entity.FlowForecast;
import entity.FlowHistory;
import entity.GaugeReading;
import entity.RiverGauge;
import use_case.flood_risk.RiverDataAccessInterface;
import use_case.shared.DataUnavailableException;

/**
 * River flow forecasts, flow history and river gauges from online services (no keys needed).
 * Owner: Lucas.
 *
 * <p>Flow comes from the Open-Meteo Flood API, which models daily river discharge for any
 * point and any date since 1984. Gauges and their readings come from the Water Survey of
 * Canada through api.weather.gc.ca. The flow history is large and never changes, so it is
 * saved to disk the first time and read from there afterwards.</p>
 */
public class HydrologyDataAccessObject implements RiverDataAccessInterface {

    /** Open-Meteo Flood API. */
    public static final String FLOOD_URL = "https://flood-api.open-meteo.com/v1/flood";
    /** Government of Canada hydrometric collections. */
    public static final String HYDRO_URL = "https://api.weather.gc.ca/collections";
    /** First day of the flow history. */
    public static final LocalDate HISTORY_START = LocalDate.of(1984, 1, 1);
    /** Last day of the flow history; fixed so the saved copy never goes out of date. */
    public static final LocalDate HISTORY_END = LocalDate.of(2025, 12, 31);

    private static final int HTTP_OK = 200;
    private static final Duration TIMEOUT = Duration.ofSeconds(30);

    private final HttpClient client;
    private final String floodUrl;
    private final String hydroUrl;
    private final Path cacheFolder;
    private final Clock clock;

    /**
     * Creates a river data source that uses the real services.
     *
     * @param cacheFolder where saved flow histories go, e.g. ~/.northwatch/cache/flow
     */
    public HydrologyDataAccessObject(Path cacheFolder) {
        this(HttpClient.newBuilder().connectTimeout(TIMEOUT).build(), FLOOD_URL, HYDRO_URL, cacheFolder,
                Clock.systemDefaultZone());
    }

    /**
     * Creates a river data source for any servers with the same APIs, e.g. a local test server.
     *
     * @param client      the HTTP client
     * @param floodUrl    the flood API endpoint
     * @param hydroUrl    the hydrometric collections address
     * @param cacheFolder where saved flow histories go
     * @param clock       gives today's date, to choose real-time or daily-mean gauge readings
     */
    public HydrologyDataAccessObject(HttpClient client, String floodUrl, String hydroUrl, Path cacheFolder,
                                     Clock clock) {
        this.client = client;
        this.floodUrl = floodUrl;
        this.hydroUrl = hydroUrl;
        this.cacheFolder = cacheFolder;
        this.clock = clock;
    }

    @Override
    public FlowForecast getFlowForecast(double latitude, double longitude, LocalDate from, int days) {
        return parseForecast(get(flowUrl(latitude, longitude, from, from.plusDays(days - 1L)), "river-flow"));
    }

    @Override
    public FlowHistory getFlowHistory(double latitude, double longitude) {
        final Path file = cacheFolder.resolve(String.format(Locale.ROOT, "%.2f_%.2f.json", latitude, longitude));
        final Optional<FlowHistory> saved = readSaved(file);
        if (saved.isPresent()) {
            return saved.get();
        }
        final String json = get(flowUrl(latitude, longitude, HISTORY_START, HISTORY_END), "river-flow");
        final FlowHistory history = parseHistory(json);
        save(file, json);
        return history;
    }

    @Override
    public Optional<RiverGauge> findNearestGauge(Community community, double maxKm) {
        // TODO Lucas: Water Survey of Canada stations in community.areaAround(maxKm), pick the closest
        return Optional.empty();
    }

    @Override
    public List<GaugeReading> getRecentReadings(RiverGauge gauge, LocalDate upTo) {
        // TODO Lucas: real-time (last ~30 days) or historical daily means for older dates
        throw new DataUnavailableException("Gauge readings are not implemented yet");
    }

    /**
     * Reads a flow forecast from a flood API response. Days without a value become NaN.
     *
     * @param json the response body
     * @return the forecast
     * @throws DataUnavailableException if the response has no usable flow
     */
    public static FlowForecast parseForecast(String json) {
        try {
            final JSONObject daily = new JSONObject(json).getJSONObject("daily");
            final JSONArray flows = daily.getJSONArray("river_discharge");
            final List<Double> values = new ArrayList<>();
            for (int i = 0; i < flows.length(); i++) {
                values.add(flows.optDouble(i));
            }
            return new FlowForecast(LocalDate.parse(daily.getJSONArray("time").getString(0)), values);
        } catch (JSONException | DateTimeException | IllegalArgumentException ex) {
            throw new DataUnavailableException("the river-flow service had no flow for those days", ex);
        }
    }

    /**
     * Reads past flows from a flood API response and groups them by day of the year.
     * Days without a value are skipped.
     *
     * @param json the response body
     * @return the history
     * @throws DataUnavailableException if the response is not a flood API response
     */
    public static FlowHistory parseHistory(String json) {
        try {
            final JSONObject daily = new JSONObject(json).getJSONObject("daily");
            final JSONArray days = daily.getJSONArray("time");
            final JSONArray flows = daily.getJSONArray("river_discharge");
            final Map<Integer, List<Double>> byDayOfYear = new HashMap<>();
            for (int i = 0; i < flows.length(); i++) {
                final double flow = flows.optDouble(i);
                if (!Double.isNaN(flow)) {
                    final int dayOfYear = LocalDate.parse(days.getString(i)).getDayOfYear();
                    byDayOfYear.computeIfAbsent(dayOfYear, key -> new ArrayList<>()).add(flow);
                }
            }
            return new FlowHistory(byDayOfYear);
        } catch (JSONException | DateTimeException ex) {
            throw new DataUnavailableException("the river-flow service sent an unexpected response", ex);
        }
    }

    private String flowUrl(double latitude, double longitude, LocalDate start, LocalDate end) {
        return floodUrl + String.format(Locale.ROOT, "?latitude=%.4f&longitude=%.4f", latitude, longitude)
                + "&daily=river_discharge&start_date=" + start + "&end_date=" + end;
    }

    private String get(String url, String service) {
        final HttpRequest request = HttpRequest.newBuilder(URI.create(url)).timeout(TIMEOUT).GET().build();
        try {
            final HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != HTTP_OK) {
                throw new DataUnavailableException("the " + service + " service returned HTTP "
                        + response.statusCode());
            }
            return response.body();
        } catch (IOException ex) {
            throw new DataUnavailableException("cannot reach the " + service + " service", ex);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new DataUnavailableException("the " + service + " request was interrupted", ex);
        }
    }

    /** A saved history, or empty if there is none or it cannot be read. */
    private static Optional<FlowHistory> readSaved(Path file) {
        if (!Files.exists(file)) {
            return Optional.empty();
        }
        try {
            return Optional.of(parseHistory(Files.readString(file)));
        } catch (IOException | DataUnavailableException ex) {
            return Optional.empty();
        }
    }

    /** Saves a history for next time. Failing to save only means it is downloaded again. */
    private static void save(Path file, String json) {
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, json);
        } catch (IOException ex) {
            // Not saved: the next request downloads the history again
        }
    }
}
