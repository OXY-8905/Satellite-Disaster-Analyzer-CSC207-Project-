package use_case.flood_risk;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import data_access.DemoCommunityProvider;
import entity.FlowForecast;
import entity.FlowHistory;
import entity.GaugeReading;
import entity.RiskLevel;
import entity.RiverGauge;
import entity.WeatherOutlook;
import entity.risk.FloodRiskModel;

/**
 * Tests for story 2. Owner: Lucas.
 *
 * <p>Uses fake river and weather data, the demo communities, the real flood rules and a
 * presenter that records what it receives. The rules themselves are tested in
 * {@code entity.risk}.</p>
 */
class FloodRiskInteractorTest {

    private static final String PEGUIS = "peguis-fn-mb";
    private static final LocalDate MAY_1 = LocalDate.of(2022, 5, 1);
    private static final List<Double> FORECAST = List.of(80.0, 90.0, 120.0, 150.0, 140.0, 110.0, 90.0);
    private static final RiverGauge GAUGE = new RiverGauge("05SD005", "Fisher River near Fisherton", 51.43, -97.39);
    private static final double DELTA = 1e-9;

    private FakeRiverDataAccessObject riverData;
    private FakeFloodWeatherDataAccessObject weatherData;
    private RecordingPresenter presenter;
    private FloodRiskInteractor interactor;

    @BeforeEach
    void setUp() {
        // Past flows around May 4 are 40-80 (median 60), so 90 m3/s or more is above all of them
        final FlowHistory history = new FlowHistory(Map.of(MAY_1.plusDays(3).getDayOfYear(),
                List.of(40.0, 50.0, 60.0, 70.0, 80.0)));
        riverData = new FakeRiverDataAccessObject().withFlow(new FlowForecast(MAY_1, FORECAST), history);
        // 35 mm of rain on May 2-3; no snow, cool
        final List<Double> zeros = List.of(0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0);
        weatherData = new FakeFloodWeatherDataAccessObject().withWeather(
                new WeatherOutlook(MAY_1, List.of(0.0, 20.0, 15.0, 0.0, 0.0, 0.0, 0.0), zeros, zeros));
        presenter = new RecordingPresenter();
        final Clock mayFirst = Clock.fixed(Instant.parse("2022-05-01T12:00:00Z"), ZoneOffset.UTC);
        interactor = new FloodRiskInteractor(new DemoCommunityProvider(), riverData, weatherData,
                new FloodRiskModel(), presenter, mayFirst);
    }

    private void rateFromMay1() {
        interactor.execute(new FloodRiskInputData(PEGUIS, MAY_1));
    }

    @Test
    void highFlowAndRainGiveHighRating() {
        rateFromMay1();
        assertNull(presenter.error);
        assertEquals("Peguis First Nation", presenter.output.communityName());
        // May 1: 80 m3/s is at the 90th percentile, no rain yet
        assertEquals(RiskLevel.LOW, presenter.output.dailyRatings().get(0).getLevel());
        // May 3: flow above all past flows (+45) and 35 mm of rain over 3 days (+15)
        assertEquals(60, presenter.output.dailyRatings().get(2).getScore());
        assertEquals(RiskLevel.HIGH, presenter.output.dailyRatings().get(2).getLevel());
    }

    @Test
    void ratesSevenDaysInOrder() {
        rateFromMay1();
        assertEquals(FloodRiskInteractor.DAYS, presenter.output.dailyRatings().size());
        for (int i = 0; i < FloodRiskInteractor.DAYS; i++) {
            assertEquals(MAY_1.plusDays(i), presenter.output.dailyRatings().get(i).getAsOf());
        }
    }

    @Test
    void noAsOfDateMeansToday() {
        interactor.execute(new FloodRiskInputData(PEGUIS, null));
        assertEquals(MAY_1, riverData.getAskedFrom());
        assertEquals(MAY_1, presenter.output.dailyRatings().get(0).getAsOf());
    }

    @Test
    void chartGetsForecastAndUsualFlowForEachDay() {
        rateFromMay1();
        assertEquals(FORECAST, presenter.output.forecastFlow());
        assertEquals(FloodRiskInteractor.DAYS, presenter.output.usualFlow().size());
        assertEquals(60.0, presenter.output.usualFlow().get(0), DELTA);
    }

    @Test
    void gaugeIsUsedWhenOneIsNear() {
        riverData.withGauge(GAUGE, List.of(
                new GaugeReading(GAUGE.stationId(), MAY_1.atStartOfDay().minusHours(24), 1.0, Double.NaN),
                new GaugeReading(GAUGE.stationId(), MAY_1.atStartOfDay(), 1.5, Double.NaN)));
        rateFromMay1();
        assertTrue(presenter.output.usedGauge());
        assertEquals(GAUGE.latitude(), riverData.getAskedLatitude(), DELTA);
        assertEquals(GAUGE.longitude(), riverData.getAskedLongitude(), DELTA);
        // The level rose 0.5 m, so May 1 now has the gauge's 15 points
        assertEquals(15, presenter.output.dailyRatings().get(0).getScore());
    }

    @Test
    void noGaugeStillRatesAndSaysSo() {
        rateFromMay1();
        assertNull(presenter.error);
        assertFalse(presenter.output.usedGauge());
        assertEquals(51.33, riverData.getAskedLatitude(), DELTA);
        assertEquals(-97.57, riverData.getAskedLongitude(), DELTA);
    }

    @Test
    void gaugeWithoutReadingsStillRates() {
        riverData.withGauge(GAUGE, List.of()).readingsServiceDown();
        rateFromMay1();
        assertNull(presenter.error);
        assertFalse(presenter.output.usedGauge());
    }

    @Test
    void missingDataGivesCannotAssessNotLow() {
        riverData.flowServiceDown();
        rateFromMay1();
        assertNull(presenter.output);
        assertEquals("Cannot assess flood risk: the river-flow service is down", presenter.error);
    }

    @Test
    void missingWeatherGivesCannotAssess() {
        weatherData.serviceDown();
        rateFromMay1();
        assertNull(presenter.output);
        assertEquals("Cannot assess flood risk: the weather service is down", presenter.error);
    }

    @Test
    void forecastForOtherDaysGivesCannotAssess() {
        riverData.withFlow(new FlowForecast(MAY_1.plusMonths(1), FORECAST),
                new FlowHistory(Map.of(MAY_1.getDayOfYear(), List.of(60.0))));
        rateFromMay1();
        assertNull(presenter.output);
        assertEquals("Cannot assess flood risk: no river-flow forecast for 2022-05-01 to 2022-05-07",
                presenter.error);
    }

    @Test
    void noPastFlowsGivesCannotAssess() {
        riverData.withFlow(new FlowForecast(MAY_1, FORECAST), new FlowHistory(Map.of()));
        rateFromMay1();
        assertNull(presenter.output);
        assertEquals("Cannot assess flood risk: no past river flows to compare with", presenter.error);
    }

    @Test
    void weatherForOtherDaysGivesCannotAssess() {
        weatherData.withWeather(new WeatherOutlook(MAY_1.minusYears(1), List.of(0.0), List.of(0.0),
                List.of(0.0)));
        rateFromMay1();
        assertNull(presenter.output);
        assertEquals("Cannot assess flood risk: no weather for 2022-05-01", presenter.error);
    }

    @Test
    void unknownCommunityFails() {
        interactor.execute(new FloodRiskInputData("nowhere", MAY_1));
        assertNull(presenter.output);
        assertEquals("Unknown community: nowhere", presenter.error);
    }

    private static final class RecordingPresenter implements FloodRiskOutputBoundary {
        private FloodRiskOutputData output;
        private String error;

        @Override
        public void prepareSuccessView(FloodRiskOutputData data) {
            output = data;
        }

        @Override
        public void prepareFailView(String message) {
            error = message;
        }
    }
}
