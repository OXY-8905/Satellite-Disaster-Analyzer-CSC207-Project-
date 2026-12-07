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
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import entity.BoundingBox;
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
    /** Real-time gauge readings are kept this many days; older dates use daily means. */
    public static final int REAL_TIME_DAYS = 30;

    private static final int HTTP_OK = 200;
    private static final Duration TIMEOUT = Duration.ofSeconds(30);
    private static final int READINGS_DAYS = 2;
    /** A daily mean stands for the whole day, so it is placed at noon. */
    private static final LocalTime DAILY_MEAN_TIME = LocalTime.NOON;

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
        final BoundingBox area = community.areaAround(maxKm);
        final String url = hydroUrl + "/hydrometric-stations/items?f=json&limit=500&STATUS_EN=Active"
                + String.format(Locale.ROOT, "&bbox=%.4f,%.4f,%.4f,%.4f", area.minLon(), area.minLat(),
                area.maxLon(), area.maxLat());
        return parseGauges(get(url, "river gauge")).stream()
                .filter(gauge -> gauge.distanceKmTo(community) <= maxKm)
                .min(Comparator.comparingDouble(gauge -> gauge.distanceKmTo(community)));
    }

    @Override
    public List<GaugeReading> getRecentReadings(RiverGauge gauge, LocalDate upTo) {
        final LocalDate start = upTo.minusDays(READINGS_DAYS);
        final String url;
        if (upTo.isAfter(LocalDate.now(clock).minusDays(REAL_TIME_DAYS))) {
            url = hydroUrl + "/hydrometric-realtime/items?f=json&limit=10000&STATION_NUMBER=" + gauge.stationId()
                    + "&datetime=" + start + "T00:00:00Z/" + upTo + "T23:59:59Z";
        } else {
            url = hydroUrl + "/hydrometric-daily-mean/items?f=json&limit=10&STATION_NUMBER=" + gauge.stationId()
                    + "&datetime=" + start + "/" + upTo;
        }
        final List<GaugeReading> readings = parseReadings(get(url, "river gauge"));
        readings.sort(Comparator.comparing(GaugeReading::time));
        return readings;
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

    /**
     * Reads river gauges from a hydrometric-stations response.
     *
     * @param json the GeoJSON response body
     * @return the gauges, in the order received
     * @throws DataUnavailableException if the response is not a station list
     */
    public static List<RiverGauge> parseGauges(String json) {
        try {
            final JSONArray features = new JSONObject(json).getJSONArray("features");
            final List<RiverGauge> gauges = new ArrayList<>();
            for (int i = 0; i < features.length(); i++) {
                final JSONObject feature = features.getJSONObject(i);
                final JSONObject properties = feature.getJSONObject("properties");
                final JSONArray point = feature.getJSONObject("geometry").getJSONArray("coordinates");
                gauges.add(new RiverGauge(properties.getString("STATION_NUMBER"),
                        properties.getString("STATION_NAME"), point.getDouble(1), point.getDouble(0)));
            }
            return gauges;
        } catch (JSONException ex) {
            throw new DataUnavailableException("the river gauge service sent an unexpected response", ex);
        }
    }

    /**
     * Reads gauge readings from a hydrometric-realtime or hydrometric-daily-mean response.
     * Real-time readings keep their local time; daily means are placed at noon.
     * A missing level or flow becomes NaN.
     *
     * @param json the GeoJSON response body
     * @return the readings, in the order received
     * @throws DataUnavailableException if the response is not a list of readings
     */
    public static List<GaugeReading> parseReadings(String json) {
        try {
            final JSONArray features = new JSONObject(json).getJSONArray("features");
            final List<GaugeReading> readings = new ArrayList<>();
            for (int i = 0; i < features.length(); i++) {
                final JSONObject properties = features.getJSONObject(i).getJSONObject("properties");
                final LocalDateTime time;
                if (properties.has("DATETIME_LST")) {
                    time = OffsetDateTime.parse(properties.getString("DATETIME_LST")).toLocalDateTime();
                } else {
                    time = LocalDate.parse(properties.getString("DATE")).atTime(DAILY_MEAN_TIME);
                }
                readings.add(new GaugeReading(properties.getString("STATION_NUMBER"), time,
                        properties.optDouble("LEVEL"), properties.optDouble("DISCHARGE")));
            }
            return readings;
        } catch (JSONException | DateTimeException ex) {
            throw new DataUnavailableException("the river gauge service sent an unexpected response", ex);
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
