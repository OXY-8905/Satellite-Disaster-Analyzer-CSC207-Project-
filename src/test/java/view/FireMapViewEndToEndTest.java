package view;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Component;
import java.awt.Container;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.InvocationTargetException;
import java.net.InetSocketAddress;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.function.BooleanSupplier;

import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.sun.net.httpserver.HttpServer;

import data_access.DemoCommunityProvider;
import data_access.FirmsCsvParser;
import data_access.FirmsDataAccessObject;
import data_access.WindDataAccessObject;
import entity.risk.WildfireRiskModel;
import interface_adapter.ViewModel;
import interface_adapter.nearby_fires.NearbyFiresController;
import interface_adapter.nearby_fires.NearbyFiresPresenter;
import interface_adapter.nearby_fires.NearbyFiresState;
import use_case.nearby_fires.NearbyFiresInteractor;

/**
 * End-to-end test for story 3: the real wildfire screen and the full stack, wired like AppBuilder
 * but with FIRMS and the wind service pointed at a local server. No window is opened, so it runs in
 * CI. Owner: Hamza.
 *
 * <p>The saved FIRMS sample has three fires near Peguis (about 9, 12 and 35 km away); the wind is
 * from 30 degrees, which is the direction of the nearest fire.</p>
 */
class FireMapViewEndToEndTest {

  private static final long TIMEOUT_MS = 5000;
  private static final String WIND = "{\"hourly\":{\"wind_direction_10m\":[30,30],\"wind_speed_10m\":[10,12]}}";

  private HttpServer server;
  private int firmsStatus = 200;
  private FireMapView view;

  @BeforeEach
  void setUp() throws IOException {
    final byte[] csv;
    try (InputStream in = getClass().getResourceAsStream("/firms/sample.csv")) {
      csv = in.readAllBytes();
    }
    server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext("/api/area/csv", exchange -> reply(exchange, firmsStatus, csv));
    server.createContext("/forecast", exchange -> reply(exchange, 200, WIND.getBytes(StandardCharsets.UTF_8)));
    server.start();
    final String base = "http://127.0.0.1:" + server.getAddress().getPort();

    final ViewModel<NearbyFiresState> viewModel = new ViewModel<>("nearby fires");
    viewModel.setState(new NearbyFiresState());
    view = new FireMapView(viewModel);
    view.setCommunityChoices(List.of("peguis-fn-mb", "jasper-ab"));
    final NearbyFiresInteractor interactor = new NearbyFiresInteractor(new DemoCommunityProvider(),
        new FirmsDataAccessObject("testkey", new FirmsCsvParser(), HttpClient.newHttpClient(),
            base + "/api/area/csv"),
        new WindDataAccessObject(HttpClient.newHttpClient(), base + "/forecast", base + "/archive"),
        new WildfireRiskModel(), new NearbyFiresPresenter(viewModel));
    view.setController(new NearbyFiresController(interactor));
  }

  private static void reply(com.sun.net.httpserver.HttpExchange exchange, int status, byte[] body)
      throws IOException {
    exchange.sendResponseHeaders(status, body.length);
    try (OutputStream out = exchange.getResponseBody()) {
      out.write(body);
    }
  }

  @AfterEach
  void tearDown() {
    server.stop(0);
  }

  @Test
  void userChecksForFiresAndSeesTheSummaryRatingAndReasons() throws Exception {
    final JButton check = find("checkButton", JButton.class);
    final JLabel summary = find("summaryLabel", JLabel.class);

    onEdt(check::doClick);
    waitUntil(() -> summary.getText().contains("Threat:") && check.isEnabled());

    assertTrue(summary.getText().startsWith("3 fires, nearest 9 km NE"), summary.getText());
    assertTrue(summary.getText().endsWith("Threat: Severe"), summary.getText());
    final JList<?> reasons = find("reasonsList", JList.class);
    assertEquals("Nearest fire is 9 km away (+60 points)", reasons.getModel().getElementAt(0));
    assertTrue(reasons.getModel().getSize() >= 3);
  }

  @Test
  void aSmallRadiusLeavesOutFiresThatAreTooFar() throws Exception {
    final JLabel summary = find("summaryLabel", JLabel.class);
    final JButton check = find("checkButton", JButton.class);

    onEdt(() -> {
      find("radiusSpinner", javax.swing.JSpinner.class).setValue(25);
      check.doClick();
    });
    waitUntil(() -> summary.getText().contains("Threat:") && check.isEnabled());

    // The 35 km fire is outside a 25 km radius.
    assertTrue(summary.getText().startsWith("2 fires"), summary.getText());
  }

  @Test
  void whenFireDataIsUnavailableTheScreenShowsAnErrorNotARating() throws Exception {
    firmsStatus = 500;
    final JLabel summary = find("summaryLabel", JLabel.class);
    final JButton check = find("checkButton", JButton.class);

    onEdt(check::doClick);
    waitUntil(() -> summary.getText().startsWith("Fire data is unavailable") && check.isEnabled());

    assertTrue(!summary.getText().contains("Threat:"));
  }

  @Test
  void aBadDateAsksTheUserToRetypeIt() throws Exception {
    onEdt(() -> {
      find("asOfField", JTextField.class).setText("22/07/2024");
      find("checkButton", JButton.class).doClick();
    });

    assertTrue(find("summaryLabel", JLabel.class).getText().startsWith("Type the date as yyyy-mm-dd"));
  }

  // ---------------- helpers ----------------

  private <T extends Component> T find(String name, Class<T> type) {
    final Component found = find(view, name);
    if (found == null) {
      throw new AssertionError("no component named " + name);
    }
    return type.cast(found);
  }

  private static Component find(Container parent, String name) {
    for (Component child : parent.getComponents()) {
      if (name.equals(child.getName())) {
        return child;
      }
      if (child instanceof Container container) {
        final Component inside = find(container, name);
        if (inside != null) {
          return inside;
        }
      }
    }
    return null;
  }

  private static void onEdt(Runnable action) throws InterruptedException, InvocationTargetException {
    SwingUtilities.invokeAndWait(action);
  }

  private static void waitUntil(BooleanSupplier condition) throws Exception {
    final long deadline = System.currentTimeMillis() + TIMEOUT_MS;
    while (System.currentTimeMillis() < deadline) {
      final boolean[] ok = {false};
      SwingUtilities.invokeAndWait(() -> ok[0] = condition.getAsBoolean());
      if (ok[0]) {
        return;
      }
      Thread.sleep(25);
    }
    throw new AssertionError("timed out waiting for the screen to update");
  }
}

