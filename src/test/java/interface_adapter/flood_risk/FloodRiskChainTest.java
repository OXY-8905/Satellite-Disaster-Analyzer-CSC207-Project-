package interface_adapter.flood_risk;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import data_access.DemoCommunityProvider;
import entity.FlowForecast;
import entity.FlowHistory;
import entity.GaugeReading;
import entity.RiverGauge;
import entity.WeatherOutlook;
import entity.risk.FloodRiskModel;
import interface_adapter.ViewModel;
import use_case.flood_risk.FakeFloodWeatherDataAccessObject;
import use_case.flood_risk.FakeRiverDataAccessObject;
import use_case.flood_risk.FloodRiskInteractor;

/**
 * Integration test for story 2: controller -> interactor -> presenter -> view model, with the
 * demo communities, the real flood rules and fake river and weather data. Owner: Lucas.
 */
class FloodRiskChainTest {

    private static final String PEGUIS = "peguis-fn-mb";
    private static final LocalDate MAY_1 = LocalDate.of(2022, 5, 1);
    private static final List<Double> FORECAST = List.of(80.0, 90.0, 120.0, 150.0, 140.0, 110.0, 90.0);

    private final ViewModel<FloodRiskState> viewModel = new ViewModel<>("flood risk");
    private FakeRiverDataAccessObject riverData;
    private FloodRiskController controller;

    @BeforeEach
    void setUp() {
        // Same week as FloodRiskInteractorTest: past flows 40-80, 35 mm of rain on May 2-3
        riverData = new FakeRiverDataAccessObject().withFlow(new FlowForecast(MAY_1, FORECAST),
                new FlowHistory(Map.of(MAY_1.plusDays(3).getDayOfYear(), List.of(40.0, 50.0, 60.0, 70.0, 80.0))));
        final List<Double> zeros = List.of(0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0);
        final FakeFloodWeatherDataAccessObject weatherData = new FakeFloodWeatherDataAccessObject().withWeather(
                new WeatherOutlook(MAY_1, List.of(0.0, 20.0, 15.0, 0.0, 0.0, 0.0, 0.0), zeros, zeros));
        viewModel.setState(new FloodRiskState());
        final FloodRiskInteractor interactor = new FloodRiskInteractor(new DemoCommunityProvider(), riverData,
                weatherData, new FloodRiskModel(), new FloodRiskPresenter(viewModel));
        controller = new FloodRiskController(interactor);
    }

    @Test
    void assessShowsTheWeekOnScreen() {
        controller.execute(PEGUIS, MAY_1);
        final FloodRiskState state = viewModel.getState();
        assertEquals("", state.getError());
        assertEquals("Peguis First Nation", state.getHeading());
        assertEquals("High", state.getOverallLevel());
        assertEquals(List.of("Sun 1 May: Low", "Mon 2 May: Moderate", "Tue 3 May: High", "Wed 4 May: High",
                "Thu 5 May: Moderate", "Fri 6 May: Moderate", "Sat 7 May: Moderate"), state.getDailyLevels());
        assertEquals(List.of(
                "Forecast river flow of 120 m3/s is higher than 99% of past flows for this time of year (+45 points)",
                "35.0 mm of rain over 3 days (+15 points)"), state.getReasons());
        assertEquals(FORECAST, state.getForecastFlow());
        assertEquals(FloodRiskPresenter.NO_GAUGE_NOTE, state.getNote());
    }

    @Test
    void risingGaugeRaisesTheRatingAndRemovesTheNote() {
        final RiverGauge gauge = new RiverGauge("05SD005", "Fisher River near Fisherton", 51.43, -97.39);
        riverData.withGauge(gauge, List.of(
                new GaugeReading(gauge.stationId(), MAY_1.atStartOfDay().minusHours(24), 1.0, Double.NaN),
                new GaugeReading(gauge.stationId(), MAY_1.atStartOfDay(), 1.5, Double.NaN)));
        controller.execute(PEGUIS, MAY_1);
        // The river rose 0.5 m in a day (+15), so May 3 goes from 60 to 75 points
        assertEquals("Severe", viewModel.getState().getOverallLevel());
        assertEquals(3, viewModel.getState().getReasons().size());
        assertEquals("", viewModel.getState().getNote());
    }

    @Test
    void missingDataShowsCannotAssessInsteadOfTheOldRating() {
        controller.execute(PEGUIS, MAY_1);
        riverData.flowServiceDown();
        controller.execute(PEGUIS, MAY_1);
        final FloodRiskState state = viewModel.getState();
        assertEquals("Cannot assess flood risk: the river-flow service is down", state.getError());
        assertEquals("", state.getOverallLevel());
        assertTrue(state.getDailyLevels().isEmpty());
        assertTrue(state.getReasons().isEmpty());
    }
}
