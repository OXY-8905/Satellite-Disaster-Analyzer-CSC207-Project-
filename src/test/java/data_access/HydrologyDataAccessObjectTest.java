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
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.sun.net.httpserver.HttpServer;

import entity.FlowForecast;
import entity.FlowHistory;
import use_case.shared.DataUnavailableException;

/**
 * Tests the river data source against a local server that replays saved responses, so no
 * internet is needed. Owner: Lucas.
 */
class HydrologyDataAccessObjectTest {

    private static final LocalDate MAY_1 = LocalDate.of(2022, 5, 1);
    /** 1-2 May in 2021 and 2022, with one day missing. */
    private static final String HISTORY = "{\"daily\":{\"time\":[\"2021-05-01\",\"2021-05-02\",\"2022-05-01\","
            + "\"2022-05-02\"],\"river_discharge\":[10.0,12.5,null,14.0]}}";
    private static final double DELTA = 1e-9;

    @TempDir
    private Path cacheFolder;

    private HttpServer server;
    /** Response body for each path; the server answers "{}" for any other path. */
    private final Map<String, String> bodies = new ConcurrentHashMap<>();
    /** Every path and query the server was asked for, in order. */
    private final List<String> requests = new CopyOnWriteArrayList<>();
    private volatile int status = 200;

    @BeforeEach
    void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            requests.add(exchange.getRequestURI().toString());
            final byte[] body = bodies.getOrDefault(exchange.getRequestURI().getPath(), "{}")
                    .getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, body.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(body);
            }
        });
        server.start();
    }

    @AfterEach
    void tearDown() {
        server.stop(0);
    }

    private HydrologyDataAccessObject dao() {
        final String base = "http://127.0.0.1:" + server.getAddress().getPort();
        final Clock today = Clock.fixed(Instant.parse("2026-12-07T12:00:00Z"), ZoneOffset.UTC);
        return new HydrologyDataAccessObject(HttpClient.newHttpClient(), base + "/flood", base + "/collections",
                cacheFolder, today);
    }

    private static String sample(String name) throws IOException {
        try (InputStream in = HydrologyDataAccessObjectTest.class.getResourceAsStream("/hydrology/" + name)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    void forecastIsReadFromTheResponse() throws IOException {
        bodies.put("/flood", sample("forecast.json"));
        final FlowForecast forecast = dao().getFlowForecast(51.43, -97.39, MAY_1, 7);
        assertEquals(MAY_1, forecast.firstDay());
        assertEquals(7, forecast.dailyFlowM3s().size());
        assertEquals(90.41, forecast.flowOn(MAY_1.plusDays(6)), DELTA);
    }

    @Test
    void forecastAsksForThePlaceAndDays() throws IOException {
        bodies.put("/flood", sample("forecast.json"));
        dao().getFlowForecast(51.43, -97.39, MAY_1, 7);
        assertEquals("/flood?latitude=51.4300&longitude=-97.3900&daily=river_discharge"
                + "&start_date=2022-05-01&end_date=2022-05-07", requests.get(0));
    }

    @Test
    void missingFlowsBecomeNaN() {
        final FlowForecast forecast = HydrologyDataAccessObject.parseForecast(
                "{\"daily\":{\"time\":[\"2022-05-01\",\"2022-05-02\"],\"river_discharge\":[null,5.0]}}");
        assertTrue(Double.isNaN(forecast.flowOn(MAY_1)));
        assertEquals(5.0, forecast.flowOn(MAY_1.plusDays(1)), DELTA);
    }

    @Test
    void noFlowAtAllIsUnavailable() {
        assertThrows(DataUnavailableException.class, () -> HydrologyDataAccessObject.parseForecast(
                "{\"daily\":{\"time\":[\"2022-05-01\"],\"river_discharge\":[null]}}"));
    }

    @Test
    void unexpectedResponseIsUnavailable() {
        assertThrows(DataUnavailableException.class, () -> dao().getFlowForecast(51.43, -97.39, MAY_1, 7));
    }

    @Test
    void serverErrorIsUnavailable() {
        status = 500;
        final DataUnavailableException ex = assertThrows(DataUnavailableException.class,
                () -> dao().getFlowForecast(51.43, -97.39, MAY_1, 7));
        assertEquals("the river-flow service returned HTTP 500", ex.getMessage());
    }

    @Test
    void unreachableServiceIsUnavailable() {
        final HydrologyDataAccessObject dao = dao();
        server.stop(0);
        final DataUnavailableException ex = assertThrows(DataUnavailableException.class,
                () -> dao.getFlowForecast(51.43, -97.39, MAY_1, 7));
        assertEquals("cannot reach the river-flow service", ex.getMessage());
    }

    @Test
    void historyGroupsFlowsByDayOfYearAndSkipsGaps() {
        final FlowHistory history = HydrologyDataAccessObject.parseHistory(HISTORY);
        assertEquals(List.of(10.0), history.flowsByDayOfYear().get(LocalDate.of(2021, 5, 1).getDayOfYear()));
        assertEquals(List.of(12.5, 14.0), history.flowsByDayOfYear().get(LocalDate.of(2021, 5, 2).getDayOfYear()));
    }

    @Test
    void historyIsDownloadedOnceThenReadFromDisk() {
        bodies.put("/flood", HISTORY);
        dao().getFlowHistory(51.43, -97.39);
        server.stop(0);
        final FlowHistory saved = dao().getFlowHistory(51.43, -97.39);
        assertEquals(1, requests.size());
        assertTrue(requests.get(0).contains("&start_date=1984-01-01&end_date=2025-12-31"));
        assertTrue(Files.exists(cacheFolder.resolve("51.43_-97.39.json")));
        assertEquals(List.of(10.0), saved.flowsByDayOfYear().get(LocalDate.of(2021, 5, 1).getDayOfYear()));
    }

    @Test
    void unreadableSavedHistoryIsDownloadedAgain() throws IOException {
        Files.writeString(cacheFolder.resolve("51.43_-97.39.json"), "not json");
        bodies.put("/flood", HISTORY);
        dao().getFlowHistory(51.43, -97.39);
        assertEquals(1, requests.size());
        assertEquals(HISTORY, Files.readString(cacheFolder.resolve("51.43_-97.39.json")));
    }
}
