package data_access;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.net.http.HttpClient;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import entity.ImageType;
import entity.SatelliteImage;
import use_case.compare_imagery.CompareImageryDataAccessInterface;
import use_case.compare_imagery.FakeImageryDataAccessObject;
import use_case.shared.DataUnavailableException;

/**
 * The GIBS source, run against a small local web server instead of NASA, so it needs no internet.
 * It meets the shared contract and builds the request GIBS expects. Owner: Youssef.
 */
class GibsImageryDataAccessObjectTest extends ImageryContractTest {

    private HttpServer server;
    private final List<String> queries = new ArrayList<>();

    @BeforeEach
    void startServer() {
        try {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
        server.createContext("/wms.cgi", this::answer);
        server.start();
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    /** Answers like GIBS: a PNG for KNOWN, an XML error with HTTP 200 for any other date. */
    private void answer(HttpExchange exchange) throws IOException {
        final String query = exchange.getRequestURI().getRawQuery();
        queries.add(query);
        final byte[] body;
        if (query.contains("TIME=" + KNOWN)) {
            final SatelliteImage picture = new FakeImageryDataAccessObject().with(KNOWN, COLOUR)
                    .getImage(AREA, ImageType.FALSE_COLOUR, KNOWN, WIDTH, HEIGHT);
            final ByteArrayOutputStream png = new ByteArrayOutputStream();
            ImagePngCodec.write(picture, png);
            body = png.toByteArray();
            exchange.getResponseHeaders().add("Content-Type", "image/png");
        } else {
            try (InputStream in = getClass().getResourceAsStream("/gibs/service_exception.xml")) {
                body = in.readAllBytes();
            }
            exchange.getResponseHeaders().add("Content-Type", "text/xml");
        }
        exchange.sendResponseHeaders(200, body.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(body);
        }
    }

    private String baseUrl() {
        return "http://127.0.0.1:" + server.getAddress().getPort() + "/wms.cgi";
    }

    @Override
    CompareImageryDataAccessInterface createSource() {
        return new GibsImageryDataAccessObject(HttpClient.newHttpClient(), baseUrl());
    }

    @Test
    void requestsPngOfTheRightLayerAreaAndDate() {
        createSource().getImage(AREA, ImageType.FALSE_COLOUR, KNOWN, WIDTH, HEIGHT);
        final String query = queries.get(0);

        assertTrue(query.contains("REQUEST=GetMap"), query);
        assertTrue(query.contains("FORMAT=image/png"), query);
        assertTrue(query.contains("LAYERS=MODIS_Terra_CorrectedReflectance_Bands721"), query);
        assertTrue(query.contains("CRS=EPSG:4326"), query);
        assertTrue(query.contains("WIDTH=8&HEIGHT=4"), query);
        assertTrue(query.contains("TIME=2022-05-02"), query);
    }

    @Test
    void boundingBoxPutsLatitudeFirst() {
        final String url = GibsImageryDataAccessObject.buildUrl("http://x/wms", AREA, ImageType.NATURAL_COLOUR,
                KNOWN, WIDTH, HEIGHT);
        final String bbox = url.substring(url.indexOf("BBOX=") + "BBOX=".length(), url.indexOf("&WIDTH"));
        final String[] parts = bbox.split(",");

        assertEquals(AREA.minLat(), Double.parseDouble(parts[0]), 1e-4);
        assertEquals(AREA.minLon(), Double.parseDouble(parts[1]), 1e-4);
        assertEquals(AREA.maxLat(), Double.parseDouble(parts[2]), 1e-4);
        assertEquals(AREA.maxLon(), Double.parseDouble(parts[3]), 1e-4);
        assertTrue(url.contains("LAYERS=MODIS_Terra_CorrectedReflectance_TrueColor"), url);
    }

    @Test
    void everyPictureTypeHasALayer() {
        for (final ImageType type : ImageType.values()) {
            assertTrue(GibsImageryDataAccessObject.LAYERS.containsKey(type), type.toString());
        }
    }

    @Test
    void unreachableServerThrowsDataUnavailable() {
        final String url = baseUrl();
        server.stop(0);
        final GibsImageryDataAccessObject source = new GibsImageryDataAccessObject(HttpClient.newHttpClient(), url);

        assertThrows(DataUnavailableException.class,
                () -> source.getImage(AREA, ImageType.FALSE_COLOUR, KNOWN, WIDTH, HEIGHT));
    }

    @Test
    void notAnImageThrowsDataUnavailable() {
        assertThrows(DataUnavailableException.class,
                () -> ImagePngCodec.decode("hello".getBytes(), ImageType.FALSE_COLOUR, KNOWN, AREA));
    }
}
