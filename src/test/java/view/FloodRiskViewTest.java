package view;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.awt.Component;
import java.awt.Container;
import java.lang.reflect.InvocationTargetException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JSpinner;
import javax.swing.SwingUtilities;

import org.jfree.chart.ChartPanel;
import org.jfree.data.category.CategoryDataset;
import org.junit.jupiter.api.Test;

import data_access.DemoCommunityProvider;
import entity.Community;
import entity.FlowForecast;
import entity.FlowHistory;
import entity.WeatherOutlook;
import entity.risk.FloodRiskModel;
import interface_adapter.ViewModel;
import interface_adapter.flood_risk.FloodRiskController;
import interface_adapter.flood_risk.FloodRiskPresenter;
import interface_adapter.flood_risk.FloodRiskState;
import use_case.flood_risk.FakeFloodWeatherDataAccessObject;
import use_case.flood_risk.FakeRiverDataAccessObject;
import use_case.flood_risk.FloodRiskInteractor;
import use_case.flood_risk.FloodWeatherDataAccessInterface;

/**
 * Tests the flood risk screen with all of story 2 behind it: controller, interactor with the real
 * flood rules, presenter and view model, with fake river and weather data. No window is opened,
 * so it runs in CI. Owner: Lucas.
 */
class FloodRiskViewTest {

    private static final long TIMEOUT_MS = 5000;
    private static final double DELTA = 1e-9;
    private static final LocalDate MAY_1 = LocalDate.of(2022, 5, 1);
    private static final List<Double> ZEROS = List.of(0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0);
    /** Same week as FloodRiskChainTest: 35 mm of rain on May 2-3. */
    private static final WeatherOutlook RAINY_WEEK =
            new WeatherOutlook(MAY_1, List.of(0.0, 20.0, 15.0, 0.0, 0.0, 0.0, 0.0), ZEROS, ZEROS);
    private static final String HIGH_DAY = "Tue 3 May: High";

    private final ViewModel<FloodRiskState> viewModel = new ViewModel<>("flood risk");
    /** Past flows 40-80 m3/s, so the usual flow is 60. */
    private final FakeRiverDataAccessObject riverData = new FakeRiverDataAccessObject().withFlow(
            new FlowForecast(MAY_1, List.of(80.0, 90.0, 120.0, 150.0, 140.0, 110.0, 90.0)),
            new FlowHistory(Map.of(MAY_1.plusDays(3).getDayOfYear(), List.of(40.0, 50.0, 60.0, 70.0, 80.0))));
    private FloodRiskView view;

    @Test
    void chosenCommunityAndDateAreRated() throws Exception {
        open(new FakeFloodWeatherDataAccessObject().withWeather(RAINY_WEEK));
        assessPeguisOnMayFirst();
        waitUntil(() -> "Peguis First Nation: High flood risk".equals(text("levelLabel")));
        assertEquals(MAY_1, riverData.getAskedFrom());
        assertEquals(FloodRiskPresenter.NO_GAUGE_NOTE, text("messageLabel"));
    }

    @Test
    void windowKeepsRespondingWhileTheDataDownloads() throws Exception {
        final CountDownLatch release = new CountDownLatch(1);
        open(new FakeFloodWeatherDataAccessObject() {
            @Override
            public WeatherOutlook getWeather(Community community, LocalDate from, int days) {
                try {
                    release.await(TIMEOUT_MS, TimeUnit.MILLISECONDS);
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                }
                return RAINY_WEEK;
            }
        });
        // The click returns while the download is still going
        assessPeguisOnMayFirst();
        assertFalse(find("assessButton", JButton.class).isEnabled());
        assertEquals(FloodRiskView.WORKING, text("messageLabel"));

        release.countDown();
        waitUntil(() -> find("assessButton", JButton.class).isEnabled());
        assertEquals("Peguis First Nation: High flood risk", text("levelLabel"));
    }

    @Test
    void unexpectedErrorIsShownAndTheButtonComesBack() throws Exception {
        open(new FakeFloodWeatherDataAccessObject() {
            @Override
            public WeatherOutlook getWeather(Community community, LocalDate from, int days) {
                throw new IllegalStateException("the fake broke");
            }
        });
        assessPeguisOnMayFirst();
        waitUntil(() -> find("assessButton", JButton.class).isEnabled());
        assertEquals("Something went wrong: the fake broke", text("messageLabel"));
    }

    @Test
    void chartShowsForecastAndUsualFlowForEachDay() throws Exception {
        open(new FakeFloodWeatherDataAccessObject().withWeather(RAINY_WEEK));
        assessPeguisOnMayFirst();
        waitUntil(() -> find("assessButton", JButton.class).isEnabled() && !text("levelLabel").isBlank());

        final CategoryDataset flows = chartData();
        assertEquals(7, flows.getColumnCount());
        assertEquals(HIGH_DAY, flows.getColumnKey(2));
        assertEquals(120.0, flows.getValue(FloodRiskView.FORECAST_LINE, HIGH_DAY).doubleValue(), DELTA);
        assertEquals(60.0, flows.getValue(FloodRiskView.USUAL_LINE, HIGH_DAY).doubleValue(), DELTA);
        assertEquals(2, find("reasonsList", JList.class).getModel().getSize());
    }

    @Test
    void missingDataClearsTheOldRatingAndChart() throws Exception {
        open(new FakeFloodWeatherDataAccessObject().withWeather(RAINY_WEEK));
        assessPeguisOnMayFirst();
        waitUntil(() -> find("assessButton", JButton.class).isEnabled() && !text("levelLabel").isBlank());

        riverData.flowServiceDown();
        onEdt(() -> find("assessButton", JButton.class).doClick());
        waitUntil(() -> text("messageLabel").startsWith("Cannot assess flood risk"));
        assertEquals(" ", text("levelLabel"));
        assertEquals(0, chartData().getColumnCount());
        assertEquals(0, find("reasonsList", JList.class).getModel().getSize());
    }

    // ---------------- helpers ----------------

    /** Builds the screen the way AppBuilder does, with the given weather source. */
    private void open(FloodWeatherDataAccessInterface weatherData) {
        viewModel.setState(new FloodRiskState());
        view = new FloodRiskView(viewModel);
        view.setCommunityChoices(List.of("jasper-ab", "peguis-fn-mb"));
        view.setController(new FloodRiskController(new FloodRiskInteractor(new DemoCommunityProvider(),
                riverData, weatherData, new FloodRiskModel(), new FloodRiskPresenter(viewModel))));
    }

    /** Picks Peguis and 1 May 2022, then clicks Assess. */
    private void assessPeguisOnMayFirst() throws Exception {
        onEdt(() -> {
            find("communityBox", JComboBox.class).setSelectedItem("peguis-fn-mb");
            find("dateSpinner", JSpinner.class).setValue(
                    Date.from(MAY_1.atStartOfDay(ZoneId.systemDefault()).toInstant()));
            find("assessButton", JButton.class).doClick();
        });
    }

    private CategoryDataset chartData() {
        return find("flowChart", ChartPanel.class).getChart().getCategoryPlot().getDataset();
    }

    private String text(String labelName) {
        return find(labelName, JLabel.class).getText();
    }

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

    /**
     * Waits for the background work and the screen update, failing after a few seconds.
     *
     * @param condition what should become true
     */
    private static void waitUntil(BooleanSupplier condition) throws Exception {
        final long deadline = System.currentTimeMillis() + TIMEOUT_MS;
        while (System.currentTimeMillis() < deadline) {
            final boolean[] done = new boolean[1];
            onEdt(() -> done[0] = condition.getAsBoolean());
            if (done[0]) {
                return;
            }
            Thread.sleep(20);
        }
        throw new AssertionError("timed out waiting for the screen to update");
    }
}
