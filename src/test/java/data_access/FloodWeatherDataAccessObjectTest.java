package data_access;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.sun.net.httpserver.HttpServer;

import entity.Community;
import entity.WeatherOutlook;
import use_case.shared.DataUnavailableException;

/**
 * Tests the flood weather source against a local server that replays a saved response, so no
 * internet is needed. Owner: Lucas.
 */
class FloodWeatherDataAccessObjectTest {

    private static final Community PEGUIS = new Community("peguis-fn-mb", "Peguis First Nation", "MB", 51.33,
            -97.57);
    private static final LocalDate MAY_1 = LocalDate.of(2022, 5, 1);
    /** What "today" is in these tests. */
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 7);
    private static final double DELTA = 1e-9;

    private HttpServer server;
    /** Every path and query the server was asked for, in order. */
    private final List<String> requests = new CopyOnWriteArrayList<>();
    private volatile String body = "{}";
    private volatile int status = 200;

    @BeforeEach
    void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            requests.add(exchange.getRequestURI().toString());
            final byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, bytes.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(bytes);
            }
        });
        server.start();
    }

    @AfterEach
    void tearDown() {
        server.stop(0);
    }

    private FloodWeatherDataAccessObject dao() {
        final String base = "http://127.0.0.1:" + server.getAddress().getPort();
        final Clock today = Clock.fixed(TODAY.atTime(12, 0).toInstant(ZoneOffset.UTC), ZoneOffset.UTC);
        return new FloodWeatherDataAccessObject(HttpClient.newHttpClient(), base + "/forecast", base + "/archive",
                today);
    }

    /** Peguis, 28 April to 4 May 2022: heavy rain on 30 April, then wet snow. */
    private static String sample() throws IOException {
        try (InputStream in = FloodWeatherDataAccessObjectTest.class.getResourceAsStream("/weather/peguis_2022.json")) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    void outlookIsReadFromTheResponse() throws IOException {
        final WeatherOutlook outlook = FloodWeatherDataAccessObject.parseOutlook(sample());
        assertEquals(LocalDate.of(2022, 4, 28), outlook.firstDay());
        assertEquals(LocalDate.of(2022, 5, 4), outlook.lastDay());
        assertEquals(38.9, outlook.rainOver(MAY_1, 3), DELTA);
        assertEquals(4.34, outlook.snowfallCm().get(3), DELTA);
        assertEquals(17.2, outlook.maxTempC().get(6), DELTA);
    }

    @Test
    void missingValuesBecomeNaN() {
        final WeatherOutlook outlook = FloodWeatherDataAccessObject.parseOutlook("{\"daily\":{\"time\":"
                + "[\"2022-05-01\"],\"precipitation_sum\":[null],\"snowfall_sum\":[0.0],"
                + "\"temperature_2m_max\":[null]}}");
        assertTrue(Double.isNaN(outlook.precipitationMm().get(0)));
        assertTrue(Double.isNaN(outlook.maxTempC().get(0)));
    }

    @Test
    void unexpectedResponseIsUnavailable() {
        assertThrows(DataUnavailableException.class, () -> FloodWeatherDataAccessObject.parseOutlook("{}"));
    }

    @Test
    void listsOfDifferentLengthsAreUnavailable() {
        assertThrows(DataUnavailableException.class, () -> FloodWeatherDataAccessObject.parseOutlook(
                "{\"daily\":{\"time\":[\"2022-05-01\"],\"precipitation_sum\":[1.0],\"snowfall_sum\":[],"
                        + "\"temperature_2m_max\":[3.0]}}"));
    }

    @Test
    void pastWeekComesFromTheArchiveWithThirtyDaysBefore() throws IOException {
        body = sample();
        dao().getWeather(PEGUIS, MAY_1, 7);
        assertEquals("/archive?latitude=51.3300&longitude=-97.5700"
                + "&daily=precipitation_sum,snowfall_sum,temperature_2m_max&timezone=auto"
                + "&start_date=2022-04-01&end_date=2022-05-07", requests.get(0));
    }

    @Test
    void thisWeekComesFromTheForecast() throws IOException {
        body = sample();
        dao().getWeather(PEGUIS, TODAY, 7);
        assertTrue(requests.get(0).startsWith("/forecast?"));
        assertTrue(requests.get(0).endsWith("&start_date=2026-11-07&end_date=2026-12-13"));
    }

    @Test
    void onlyWeeksThatAreOverComeFromTheArchive() throws IOException {
        body = sample();
        dao().getWeather(PEGUIS, TODAY.minusDays(7), 7);
        dao().getWeather(PEGUIS, TODAY.minusDays(6), 7);
        assertTrue(requests.get(0).startsWith("/archive?"));
        assertTrue(requests.get(1).startsWith("/forecast?"));
    }

    @Test
    void serverErrorIsUnavailable() {
        status = 400;
        final DataUnavailableException ex = assertThrows(DataUnavailableException.class,
                () -> dao().getWeather(PEGUIS, MAY_1, 7));
        assertEquals("the weather service returned HTTP 400", ex.getMessage());
    }

    @Test
    void unreachableServiceIsUnavailable() {
        final FloodWeatherDataAccessObject dao = dao();
        server.stop(0);
        final DataUnavailableException ex = assertThrows(DataUnavailableException.class,
                () -> dao.getWeather(PEGUIS, MAY_1, 7));
        assertEquals("cannot reach the weather service", ex.getMessage());
    }
}
