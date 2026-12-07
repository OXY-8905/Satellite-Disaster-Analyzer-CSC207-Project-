package data_access;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.sun.net.httpserver.HttpServer;

import entity.Community;
import use_case.shared.DataUnavailableException;

/**
 * Tests the wind averaging and which Open-Meteo service is asked. Owner: Hamza.
 */
class WindDataAccessObjectTest {

  private static final Community TOWN = new Community("test-mb", "Testville", "MB", 51.0, -97.0);
  private static final String WEST_WIND = "{\"hourly\":{\"time\":[\"a\",\"b\"],"
      + "\"wind_direction_10m\":[270,270],\"wind_speed_10m\":[10,20]}}";

  private HttpServer server;
  private String forecastQuery;
  private String archiveQuery;

  @BeforeEach
  void setUp() throws IOException {
    server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    serve("/forecast", WEST_WIND, true);
    serve("/archive", WEST_WIND, false);
    server.start();
  }

  private void serve(String path, String json, boolean forecast) {
    server.createContext(path, exchange -> {
      if (forecast) {
        forecastQuery = exchange.getRequestURI().getQuery();
      } else {
        archiveQuery = exchange.getRequestURI().getQuery();
      }
      final byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
      exchange.sendResponseHeaders(200, bytes.length);
      try (OutputStream out = exchange.getResponseBody()) {
        out.write(bytes);
      }
    });
  }

  @AfterEach
  void tearDown() {
    server.stop(0);
  }

  private WindDataAccessObject dao() {
    final String base = "http://127.0.0.1:" + server.getAddress().getPort();
    return new WindDataAccessObject(HttpClient.newHttpClient(), base + "/forecast", base + "/archive");
  }

  /** Smallest angle between two compass directions. */
  private static double apart(double first, double second) {
    final double diff = Math.abs(first - second) % 360;
    return diff > 180 ? 360 - diff : diff;
  }

  @Test
  void aSteadyWindGivesItsDirection() {
    assertEquals(270, WindDataAccessObject.parseDominantDirection(WEST_WIND), 0.001);
  }

  @Test
  void directionsOnEitherSideOfNorthAverageToNorthNotSouth() {
    final String json = "{\"hourly\":{\"wind_direction_10m\":[350,10],\"wind_speed_10m\":[10,10]}}";

    assertTrue(apart(0, WindDataAccessObject.parseDominantDirection(json)) < 0.001);
  }

  @Test
  void strongerWindCountsMore() {
    final String json = "{\"hourly\":{\"wind_direction_10m\":[0,90],\"wind_speed_10m\":[30,10]}}";
    final double result = WindDataAccessObject.parseDominantDirection(json);

    assertTrue(result > 0 && result < 45);
  }

  @Test
  void missingHoursAreSkipped() {
    final String json = "{\"hourly\":{\"wind_direction_10m\":[null,180,null],"
        + "\"wind_speed_10m\":[null,5,null]}}";

    assertEquals(180, WindDataAccessObject.parseDominantDirection(json), 0.001);
  }

  @Test
  void calmWindStillGivesADirection() {
    final String json = "{\"hourly\":{\"wind_direction_10m\":[90,90],\"wind_speed_10m\":[0,0]}}";

    assertEquals(90, WindDataAccessObject.parseDominantDirection(json), 0.001);
  }

  @Test
  void noUsableHoursIsReportedAsUnavailable() {
    final String json = "{\"hourly\":{\"wind_direction_10m\":[null,null],\"wind_speed_10m\":[null,null]}}";

    assertThrows(DataUnavailableException.class, () -> WindDataAccessObject.parseDominantDirection(json));
  }

  @Test
  void anUnexpectedResponseIsReportedAsUnavailable() {
    assertThrows(DataUnavailableException.class,
        () -> WindDataAccessObject.parseDominantDirection("{\"error\":true}"));
    assertThrows(DataUnavailableException.class,
        () -> WindDataAccessObject.parseDominantDirection("not json"));
  }

  @Test
  void todayIsAskedFromTheForecastService() {
    final LocalDate today = LocalDate.now();
    final double result = dao().getWindFromDegrees(TOWN, today);

    assertEquals(270, result, 0.001);
    assertTrue(forecastQuery.contains("start_date=" + today));
    assertTrue(forecastQuery.contains("end_date=" + today));
    assertTrue(forecastQuery.contains("latitude=51.0000"));
    assertTrue(forecastQuery.contains("longitude=-97.0000"));
    assertNull(archiveQuery);
  }

  @Test
  void oldDatesAreAskedFromTheArchiveService() {
    dao().getWindFromDegrees(TOWN, LocalDate.of(2023, 7, 22));

    assertTrue(archiveQuery.contains("start_date=2023-07-22"));
    assertNull(forecastQuery);
  }

  @Test
  void anUnreachableServerIsReported() {
    final WindDataAccessObject offline = new WindDataAccessObject(HttpClient.newHttpClient(),
        "http://127.0.0.1:1/forecast", "http://127.0.0.1:1/archive");

    assertThrows(DataUnavailableException.class, () -> offline.getWindFromDegrees(TOWN, LocalDate.now()));
  }
}
