package entity.risk;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import entity.Community;
import entity.FlowForecast;
import entity.FlowHistory;
import entity.Hazard;
import entity.RiskAssessment;
import entity.RiskFactor;
import entity.RiskLevel;
import entity.WeatherOutlook;

class FloodRiskModelTest {

    private final Community peguis = new Community("peguis-fn-mb", "Peguis First Nation", "MB", 51.33, -97.57);
    private final LocalDate may3 = LocalDate.of(2022, 5, 3);

    /** May 1-3 with the given daily rain and a forecast flow of 100 m3/s on May 3. */
    private FloodConditions conditions(List<Double> pastFlows, double may1Rain, double may2Rain, double may3Rain) {
        final LocalDate may1 = may3.minusDays(2);
        final List<Double> zeros = List.of(0.0, 0.0, 0.0);
        return new FloodConditions(new FlowForecast(may3, List.of(100.0)),
                new FlowHistory(Map.of(may3.getDayOfYear(), pastFlows)),
                new WeatherOutlook(may1, List.of(may1Rain, may2Rain, may3Rain), zeros, zeros), List.of());
    }

    private FloodRule always(String reason, int points) {
        return (conditions, day) -> Optional.of(new RiskFactor(reason, points));
    }

    @Test
    void calmConditionsAreLow() {
        final RiskAssessment rating = new FloodRiskModel().assess(peguis,
                conditions(List.of(90.0, 110.0, 120.0), 0.0, 0.0, 0.0), may3);
        assertEquals(0, rating.getScore());
        assertEquals(RiskLevel.LOW, rating.getLevel());
        assertTrue(rating.getFactors().isEmpty());
    }

    @Test
    void ratingIsForFloodsOnTheGivenDay() {
        final RiskAssessment rating = new FloodRiskModel().assess(peguis,
                conditions(List.of(120.0), 0.0, 0.0, 0.0), may3);
        assertEquals(Hazard.FLOOD, rating.getHazard());
        assertEquals(may3, rating.getAsOf());
        assertEquals(peguis, rating.getCommunity());
    }

    @Test
    void defaultRulesAddUp() {
        // 100 m3/s is above all 10 past flows (+45), and 30 mm of rain fell over 3 days (+15)
        final List<Double> lowPastFlows = new ArrayList<>();
        for (int i = 1; i <= 10; i++) {
            lowPastFlows.add(i * 5.0);
        }
        final RiskAssessment rating = new FloodRiskModel().assess(peguis,
                conditions(lowPastFlows, 10.0, 10.0, 10.0), may3);
        assertEquals(RiverFlowRule.VERY_HIGH_POINTS + RainRule.HEAVY_POINTS, rating.getScore());
        assertEquals(RiskLevel.HIGH, rating.getLevel());
        assertEquals(2, rating.getFactors().size());
    }

    @Test
    void addsThePointsOfEveryRuleThatApplies() {
        final FloodRiskModel model = new FloodRiskModel(List.of(always("a", 20), always("b", 30)));
        final RiskAssessment rating = model.assess(peguis, conditions(List.of(), 0.0, 0.0, 0.0), may3);
        assertEquals(50, rating.getScore());
        assertEquals(RiskLevel.HIGH, rating.getLevel());
    }

    @Test
    void rulesThatDoNotApplyAddNothing() {
        final FloodRule never = (conditions, day) -> Optional.empty();
        final FloodRiskModel model = new FloodRiskModel(List.of(never, always("a", 30)));
        final RiskAssessment rating = model.assess(peguis, conditions(List.of(), 0.0, 0.0, 0.0), may3);
        assertEquals(List.of(new RiskFactor("a", 30)), rating.getFactors());
    }

    @Test
    void eachRuleIsCheckedForTheDayBeingRated() {
        final FloodRule onlyMay3 = (conditions, day) -> day.equals(may3)
                ? Optional.of(new RiskFactor("May 3", 40)) : Optional.empty();
        final FloodRiskModel model = new FloodRiskModel(List.of(onlyMay3));
        final FloodConditions conditions = conditions(List.of(), 0.0, 0.0, 0.0);
        assertEquals(40, model.assess(peguis, conditions, may3).getScore());
        assertEquals(0, model.assess(peguis, conditions, may3.plusDays(1)).getScore());
    }
}
