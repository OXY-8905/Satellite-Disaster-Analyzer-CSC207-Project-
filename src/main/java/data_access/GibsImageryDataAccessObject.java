package data_access;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.LocalDate;
import java.util.Locale;
import java.util.Map;

import entity.BoundingBox;
import entity.ImageType;
import entity.SatelliteImage;
import use_case.compare_imagery.CompareImageryDataAccessInterface;
import use_case.shared.DataUnavailableException;

/**
 * Satellite pictures from NASA GIBS (Global Imagery Browse Services), no key needed. Owner: Youssef.
 *
 * <p>Uses the GIBS WMS endpoint in the plain latitude/longitude projection (EPSG:4326), so the
 * picture lines up with {@link BoundingBox#toPixel}. Pictures are always requested as PNG:
 * JPEG compression shifts colours and would break the colour-based classifiers.</p>
 *
 * <p>Fetching and decoding are split ({@link #buildUrl} and {@link ImagePngCodec#decode}) so both
 * can be tested without the internet.</p>
 */
public class GibsImageryDataAccessObject implements CompareImageryDataAccessInterface {

    /** The real service. */
    public static final String DEFAULT_BASE_URL = "https://gibs.earthdata.nasa.gov/wms/epsg4326/best/wms.cgi";

    /**
     * GIBS layer for each picture type. If GIBS renames a layer, change it here.
     * Bands 7-2-1 is the false-colour combination the classifiers expect.
     */
    static final Map<ImageType, String> LAYERS = Map.of(
            ImageType.NATURAL_COLOUR, "MODIS_Terra_CorrectedReflectance_TrueColor",
            ImageType.FALSE_COLOUR, "MODIS_Terra_CorrectedReflectance_Bands721",
            ImageType.FLOOD_MAP, "MODIS_Combined_Flood_2-Day");

    private static final int HTTP_OK = 200;
    private static final Duration TIMEOUT = Duration.ofSeconds(30);
    private static final String PNG = "image/png";

    private final HttpClient client;
    private final String baseUrl;

    /** Creates a source that uses the real GIBS service. */
    public GibsImageryDataAccessObject() {
        this(HttpClient.newBuilder().connectTimeout(TIMEOUT).followRedirects(HttpClient.Redirect.NORMAL).build(),
                DEFAULT_BASE_URL);
    }

    /**
     * Creates a source against any server with the same API, e.g. a local test server.
     *
     * @param client  the HTTP client
     * @param baseUrl the WMS endpoint
     */
    public GibsImageryDataAccessObject(HttpClient client, String baseUrl) {
        this.client = client;
        this.baseUrl = baseUrl;
    }

    @Override
    public SatelliteImage getImage(BoundingBox area, ImageType type, LocalDate date, int width, int height) {
        final HttpRequest request = HttpRequest.newBuilder(URI.create(buildUrl(baseUrl, area, type, date,
                width, height))).timeout(TIMEOUT).GET().build();
        try {
            final HttpResponse<byte[]> response = client.send(request, HttpResponse.BodyHandlers.ofByteArray());
            if (response.statusCode() != HTTP_OK) {
                throw new DataUnavailableException("the satellite service returned HTTP " + response.statusCode());
            }
            final String contentType = response.headers().firstValue("Content-Type").orElse("");
            if (!contentType.startsWith(PNG)) {
                // GIBS answers errors (bad layer, no data for the date) with an XML message and HTTP 200.
                throw new DataUnavailableException("no satellite picture is available for " + date);
            }
            final SatelliteImage image = ImagePngCodec.decode(response.body(), type, date, area);
            if (image.getWidth() != width || image.getHeight() != height) {
                throw new DataUnavailableException("the satellite picture had the wrong size");
            }
            return image;
        } catch (IOException ex) {
            throw new DataUnavailableException("cannot reach the satellite picture service", ex);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new DataUnavailableException("the satellite picture download was interrupted", ex);
        }
    }

    /**
     * The WMS GetMap address for one picture.
     *
     * <p>WMS 1.3.0 with EPSG:4326 puts latitude before longitude in BBOX.</p>
     *
     * @param baseUrl the WMS endpoint
     * @param area    the area
     * @param type    picture type
     * @param date    the date
     * @param width   pixels across
     * @param height  pixels down
     * @return the full URL
     */
    static String buildUrl(String baseUrl, BoundingBox area, ImageType type, LocalDate date, int width, int height) {
        final String bbox = String.format(Locale.ROOT, "%.5f,%.5f,%.5f,%.5f",
                area.minLat(), area.minLon(), area.maxLat(), area.maxLon());
        return baseUrl
                + "?SERVICE=WMS&REQUEST=GetMap&VERSION=1.3.0"
                + "&LAYERS=" + LAYERS.get(type)
                + "&STYLES=&CRS=EPSG:4326"
                + "&BBOX=" + bbox
                + "&WIDTH=" + width + "&HEIGHT=" + height
                + "&FORMAT=image/png&TRANSPARENT=TRUE"
                + "&TIME=" + date;
    }
}
