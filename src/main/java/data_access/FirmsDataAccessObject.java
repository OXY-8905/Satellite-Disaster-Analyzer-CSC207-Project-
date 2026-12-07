package data_access;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;

import entity.BoundingBox;
import entity.FireDetection;
import use_case.nearby_fires.FireDataAccessInterface;
import use_case.shared.DataUnavailableException;

/**
 * Satellite fire detections from NASA FIRMS. Owner: Hamza.
 *
 * <p>The request is {@code <base>/<key>/<source>/<west,south,east,north>/<days>/<start date>}.
 * FIRMS returns the days from the start date forward, so the start is {@code lastDay - (days - 1)}.
 * Recent days come from the near-real-time VIIRS source, older days from the standard-processing
 * source (which only has data once it has been reprocessed, a couple of months later).</p>
 */
public class FirmsDataAccessObject implements FireDataAccessInterface {

    /** The real service. */
    public static final String DEFAULT_BASE_URL = "https://firms.modaps.eosdis.nasa.gov/api/area/csv";

    private static final String NEAR_REAL_TIME = "VIIRS_SNPP_NRT";
    private static final String STANDARD = "VIIRS_SNPP_SP";
    /** Days after which we assume a date has moved from the near-real-time to the standard source. */
    private static final int NEAR_REAL_TIME_DAYS = 60;
    private static final int MIN_DAYS = 1;
    private static final int MAX_DAYS = 5;
    private static final int HTTP_OK = 200;
    private static final int HTTP_TOO_MANY = 429;
    private static final Duration TIMEOUT = Duration.ofSeconds(30);

    private final String mapKey;
    private final FirmsCsvParser parser;
    private final HttpClient client;
    private final String baseUrl;

    /**
     * Creates the data access object for the real service.
     *
     * @param mapKey your FIRMS key (from ApiConfig, never hard-coded)
     * @param parser turns the CSV response into detections
     */
    public FirmsDataAccessObject(String mapKey, FirmsCsvParser parser) {
        this(mapKey, parser, HttpClient.newBuilder().connectTimeout(TIMEOUT).build(), DEFAULT_BASE_URL);
    }

    /**
     * Creates the data access object for any server with the same API, e.g. a local test server.
     *
     * @param mapKey  the FIRMS key
     * @param parser  turns the CSV response into detections
     * @param client  the HTTP client
     * @param baseUrl the area/csv endpoint, without a trailing slash
     */
    public FirmsDataAccessObject(String mapKey, FirmsCsvParser parser, HttpClient client, String baseUrl) {
        this.mapKey = mapKey;
        this.parser = parser;
        this.client = client;
        this.baseUrl = baseUrl;
    }

    @Override
    public List<FireDetection> findFires(BoundingBox area, LocalDate lastDay, int days) {
        if (mapKey == null || mapKey.isBlank()) {
            throw new DataUnavailableException("No FIRMS key: add firms.map.key to config.properties");
        }
        if (days < MIN_DAYS || days > MAX_DAYS) {
            throw new IllegalArgumentException("days must be " + MIN_DAYS + "-" + MAX_DAYS + ": " + days);
        }
        final String url = buildUrl(area, lastDay, days);
        final HttpRequest request = HttpRequest.newBuilder(URI.create(url)).timeout(TIMEOUT).GET().build();
        try {
            final HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
            // Never put the URL in a message: it contains the key.
            if (response.statusCode() == HTTP_TOO_MANY) {
                throw new DataUnavailableException("FIRMS request limit reached, try again in a few minutes");
            }
            if (response.statusCode() != HTTP_OK) {
                throw new DataUnavailableException("FIRMS returned HTTP " + response.statusCode());
            }
            return parser.parse(response.body());
        } catch (IOException ex) {
            throw new DataUnavailableException("cannot reach NASA FIRMS", ex);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new DataUnavailableException("the fire request was interrupted", ex);
        }
    }

    private String buildUrl(BoundingBox area, LocalDate lastDay, int days) {
        final LocalDate start = lastDay.minusDays(days - 1L);
        final LocalDate today = LocalDate.now(ZoneOffset.UTC);
        final String source = start.isBefore(today.minusDays(NEAR_REAL_TIME_DAYS)) ? STANDARD : NEAR_REAL_TIME;
        // FIRMS wants west,south,east,north.
        final String box = String.format(Locale.ROOT, "%.4f,%.4f,%.4f,%.4f",
            area.minLon(), area.minLat(), area.maxLon(), area.maxLat());
        return baseUrl + "/" + mapKey + "/" + source + "/" + box + "/" + days + "/" + start;
    }
}
