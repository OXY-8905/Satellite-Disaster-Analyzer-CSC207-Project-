package data_access;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.sun.net.httpserver.HttpServer;

import entity.BoundingBox;
import entity.FireDetection;
import use_case.shared.DataUnavailableException;

/**
 * Checks the request FIRMS is sent and how replies are handled, against a local server. Owner: Hamza.
 */
class FirmsDataAccessObjectTest {

  private static final BoundingBox AREA = new BoundingBox(51.0, -98.0, 52.0, -97.0);
  private static final String KEY = "secretkey123";

  private HttpServer server;
  private String lastPath;
  private int status = 200;
  private String body;

  @BeforeEach
  void setUp() throws IOException {
    try (InputStream in = getClass().getResourceAsStream("/firms/sample.csv")) {
      body = new String(in.readAllBytes(), StandardCharsets.UTF_8);
    }
    server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext("/api/area/csv", exchange -> {
      lastPath = exchange.getRequestURI().getPath();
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

  private FirmsDataAccessObject dao(String key) {
    return new FirmsDataAccessObject(key, new FirmsCsvParser(), HttpClient.newHttpClient(),
        "http://127.0.0.1:" + server.getAddress().getPort() + "/api/area/csv");
  }

  @Test
  void returnsTheParsedDetections() {
    final List<FireDetection> fires = dao(KEY).findFires(AREA, LocalDate.now(ZoneOffset.UTC), 3);

    assertEquals(3, fires.size());
  }

  @Test
  void recentDatesUseTheNearRealTimeSourceAndStartDaysBeforeTheLastDay() {
    final LocalDate today = LocalDate.now(ZoneOffset.UTC);
    dao(KEY).findFires(AREA, today, 3);

    // west,south,east,north then the day range, then the FIRST day (last day minus 2).
    assertEquals("/api/area/csv/" + KEY + "/VIIRS_SNPP_NRT/-98.0000,51.0000,-97.0000,52.0000/3/"
        + today.minusDays(2), lastPath);
  }

  @Test
  void oldDatesUseTheStandardProcessingSource() {
    dao(KEY).findFires(AREA, LocalDate.of(2023, 7, 22), 1);

    assertEquals("/api/area/csv/" + KEY + "/VIIRS_SNPP_SP/-98.0000,51.0000,-97.0000,52.0000/1/2023-07-22",
        lastPath);
  }

  @Test
  void aMissingKeyIsReportedWithoutCallingTheServer() {
    final DataUnavailableException error = assertThrows(DataUnavailableException.class,
        () -> dao("").findFires(AREA, LocalDate.now(ZoneOffset.UTC), 3));

    assertTrue(error.getMessage().contains("firms.map.key"));
    assertNull(lastPath);
  }

  @Test
  void aServerErrorIsReportedWithoutLeakingTheKey() {
    status = 500;
    final DataUnavailableException error = assertThrows(DataUnavailableException.class,
        () -> dao(KEY).findFires(AREA, LocalDate.now(ZoneOffset.UTC), 3));

    assertTrue(error.getMessage().contains("500"));
    assertFalse(error.getMessage().contains(KEY));
  }

  @Test
  void theRateLimitHasItsOwnMessage() {
    status = 429;
    final DataUnavailableException error = assertThrows(DataUnavailableException.class,
        () -> dao(KEY).findFires(AREA, LocalDate.now(ZoneOffset.UTC), 3));

    assertTrue(error.getMessage().contains("limit"));
  }

  @Test
  void anInvalidKeyReplyIsReportedAsUnavailable() {
    body = "Invalid MAP_KEY.";
    assertThrows(DataUnavailableException.class,
        () -> dao(KEY).findFires(AREA, LocalDate.now(ZoneOffset.UTC), 3));
  }

  @Test
  void anUnreachableServerIsReported() {
    final FirmsDataAccessObject offline = new FirmsDataAccessObject(KEY, new FirmsCsvParser(),
        HttpClient.newHttpClient(), "http://127.0.0.1:1/api/area/csv");

    assertThrows(DataUnavailableException.class,
        () -> offline.findFires(AREA, LocalDate.now(ZoneOffset.UTC), 3));
  }

  @Test
  void aPeriodOutsideOneToFiveDaysIsRejected() {
    assertThrows(IllegalArgumentException.class,
        () -> dao(KEY).findFires(AREA, LocalDate.now(ZoneOffset.UTC), 6));
  }
}
