package interface_adapter.flood_risk;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.Test;

import entity.Community;
import entity.Hazard;
import entity.RiskAssessment;
import entity.RiskFactor;
import interface_adapter.ViewModel;
import use_case.flood_risk.FloodRiskOutputData;

/**
 * Tests for how the 7-day flood rating is turned into screen text. Owner: Lucas.
 */
class FloodRiskPresenterTest {

    private static final Community TOWN = new Community("test-mb", "Testville", "MB", 51.0, -97.0);
    /** A Sunday. */
    private static final LocalDate MAY_1 = LocalDate.of(2022, 5, 1);
    private static final List<Double> FORECAST = List.of(80.0, 90.0, 120.0, 150.0, 140.0, 110.0, 90.0);
    private static final List<Double> USUAL = List.of(60.0, 60.0, 61.0, 62.0, 62.0, 63.0, 64.0);
    private static final RiskFactor HIGH_FLOW = new RiskFactor("River flow is very high", 45);
    private static final RiskFactor RAIN = new RiskFactor("30.0 mm of rain over 3 days", 15);

    private final ViewModel<FloodRiskState> viewModel = new ViewModel<>("flood risk");
    private final FloodRiskPresenter presenter;
    private int changes;

    FloodRiskPresenterTest() {
        viewModel.setState(new FloodRiskState());
        viewModel.addPropertyChangeListener(event -> changes++);
        presenter = new FloodRiskPresenter(viewModel);
    }

    /** One rating per day from May 1, with the given reasons each day. */
    private static FloodRiskOutputData week(boolean usedGauge, List<List<RiskFactor>> factorsPerDay) {
        final List<RiskAssessment> ratings = new ArrayList<>();
        for (int i = 0; i < factorsPerDay.size(); i++) {
            ratings.add(new RiskAssessment(TOWN, Hazard.FLOOD, MAY_1.plusDays(i), factorsPerDay.get(i)));
        }
        return new FloodRiskOutputData("Testville", ratings, FORECAST, USUAL, usedGauge);
    }

    /** A week that peaks on Tuesday May 3 with high flow and rain (60 points, High). */
    private static FloodRiskOutputData stormyWeek() {
        return week(true, List.of(List.of(), List.of(HIGH_FLOW), List.of(HIGH_FLOW, RAIN), List.of(HIGH_FLOW),
                List.of(), List.of(), List.of()));
    }

    private static FloodRiskOutputData calmWeek(boolean usedGauge) {
        return week(usedGauge, Collections.nCopies(7, List.of()));
    }

    @Test
    void headingIsTheCommunityName() {
        presenter.prepareSuccessView(stormyWeek());
        assertEquals("Testville", viewModel.getState().getHeading());
    }

    @Test
    void overallLevelIsTheHighestDay() {
        presenter.prepareSuccessView(stormyWeek());
        assertEquals("High", viewModel.getState().getOverallLevel());
    }

    @Test
    void eachDayGetsItsDateAndLevel() {
        presenter.prepareSuccessView(stormyWeek());
        assertEquals(List.of("Sun 1 May: Low", "Mon 2 May: Moderate", "Tue 3 May: High", "Wed 4 May: Moderate",
                "Thu 5 May: Low", "Fri 6 May: Low", "Sat 7 May: Low"), viewModel.getState().getDailyLevels());
    }

    @Test
    void reasonsComeFromTheHighestDayWithTheirPoints() {
        presenter.prepareSuccessView(stormyWeek());
        assertEquals(List.of("River flow is very high (+45 points)", "30.0 mm of rain over 3 days (+15 points)"),
                viewModel.getState().getReasons());
    }

    @Test
    void tiedDaysUseTheEarliest() {
        final RiskFactor snow = new RiskFactor("Snow is melting", 45);
        presenter.prepareSuccessView(week(true, List.of(List.of(), List.of(HIGH_FLOW), List.of(snow))));
        assertEquals(List.of("River flow is very high (+45 points)"), viewModel.getState().getReasons());
    }

    @Test
    void calmWeekSaysSo() {
        presenter.prepareSuccessView(calmWeek(true));
        assertEquals("Low", viewModel.getState().getOverallLevel());
        assertEquals(List.of(FloodRiskPresenter.CALM_WEEK), viewModel.getState().getReasons());
    }

    @Test
    void chartDataIsPassedOn() {
        presenter.prepareSuccessView(stormyWeek());
        assertEquals(FORECAST, viewModel.getState().getForecastFlow());
        assertEquals(USUAL, viewModel.getState().getUsualFlow());
    }

    @Test
    void noGaugeAddsANote() {
        presenter.prepareSuccessView(calmWeek(false));
        assertEquals(FloodRiskPresenter.NO_GAUGE_NOTE, viewModel.getState().getNote());
    }

    @Test
    void gaugeMeansNoNote() {
        presenter.prepareSuccessView(calmWeek(true));
        assertEquals("", viewModel.getState().getNote());
    }

    @Test
    void successClearsAnEarlierErrorAndNotifiesTheView() {
        presenter.prepareFailView("Cannot assess flood risk: the weather service is down");
        presenter.prepareSuccessView(stormyWeek());
        assertEquals("", viewModel.getState().getError());
        assertEquals(2, changes);
    }

    @Test
    void failShowsTheErrorAndNotifiesTheView() {
        presenter.prepareFailView("Cannot assess flood risk: the river-flow service is down");
        assertEquals("Cannot assess flood risk: the river-flow service is down", viewModel.getState().getError());
        assertEquals(1, changes);
    }

    @Test
    void failRemovesTheOldRatingSoItIsNotMistakenForTheNewOne() {
        presenter.prepareSuccessView(stormyWeek());
        presenter.prepareFailView("Unknown community: nowhere");
        final FloodRiskState state = viewModel.getState();
        assertEquals("", state.getHeading());
        assertEquals("", state.getOverallLevel());
        assertTrue(state.getDailyLevels().isEmpty());
        assertTrue(state.getReasons().isEmpty());
        assertTrue(state.getForecastFlow().isEmpty());
        assertEquals("", state.getNote());
    }
}
