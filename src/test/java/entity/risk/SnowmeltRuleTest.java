package entity.risk;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import entity.FlowForecast;
import entity.FlowHistory;
import entity.RiskFactor;
import entity.WeatherOutlook;

class SnowmeltRuleTest {

    private final LocalDate apr1 = LocalDate.of(2022, 4, 1);
    private final SnowmeltRule rule = new SnowmeltRule();

    /** Daily snow and maximum temperature starting on April 1, with no rain. */
    private FloodConditions weather(List<Double> snowCm, List<Double> maxTempC) {
        final List<Double> noRain = snowCm.stream().map(cm -> 0.0).toList();
        return new FloodConditions(new FlowForecast(apr1, List.of(100.0)), new FlowHistory(Map.of()),
                new WeatherOutlook(apr1, noRain, snowCm, maxTempC), List.of());
    }

    @Test
    void snowThenThreeWarmDaysAdds15() {
        final FloodConditions conditions = weather(List.of(10.0, 0.0, 0.0, 0.0), List.of(-2.0, 6.0, 8.0, 7.0));
        final Optional<RiskFactor> factor = rule.check(conditions, apr1.plusDays(3));
        assertEquals(SnowmeltRule.POINTS, factor.orElseThrow().points());
        assertTrue(factor.orElseThrow().description().contains("10.0 cm of snow"));
    }

    @Test
    void warmDaysWithoutSnowAddNoPoints() {
        final FloodConditions conditions = weather(List.of(0.0, 0.0, 0.0, 0.0), List.of(6.0, 8.0, 7.0, 9.0));
        assertTrue(rule.check(conditions, apr1.plusDays(3)).isEmpty());
    }

    @Test
    void snowWithOnlyTwoWarmDaysAddsNoPoints() {
        final FloodConditions conditions = weather(List.of(10.0, 0.0, 0.0, 0.0), List.of(-2.0, 6.0, 8.0, 2.0));
        assertTrue(rule.check(conditions, apr1.plusDays(3)).isEmpty());
    }

    @Test
    void exactly5DegreesIsNotWarm() {
        final FloodConditions conditions = weather(List.of(10.0, 0.0, 0.0, 0.0), List.of(-2.0, 5.0, 5.0, 5.0));
        assertTrue(rule.check(conditions, apr1.plusDays(3)).isEmpty());
    }

    @Test
    void aTraceOfSnowIsIgnored() {
        final FloodConditions conditions = weather(List.of(0.5, 0.0, 0.0, 0.0), List.of(-2.0, 6.0, 8.0, 7.0));
        assertTrue(rule.check(conditions, apr1.plusDays(3)).isEmpty());
    }

    @Test
    void warmDaysBeforeTheLastWeekDoNotCount() {
        // Warm on April 1-3, then cold for 7 days: April 10 sees no warm days in its last 7
        final FloodConditions conditions = weather(
                List.of(10.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0),
                List.of(6.0, 8.0, 7.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0));
        assertTrue(rule.check(conditions, apr1.plusDays(9)).isEmpty());
    }
}
