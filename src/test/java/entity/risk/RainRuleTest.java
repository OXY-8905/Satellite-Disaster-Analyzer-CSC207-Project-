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

class RainRuleTest {

    private final LocalDate may1 = LocalDate.of(2022, 5, 1);
    private final RainRule rule = new RainRule();

    /** Daily rain starting on May 1; snow and temperature stay at 0. */
    private FloodConditions rain(Double... dailyMm) {
        final List<Double> rain = List.of(dailyMm);
        final List<Double> zeros = rain.stream().map(mm -> 0.0).toList();
        return new FloodConditions(new FlowForecast(may1, List.of(100.0)), new FlowHistory(Map.of()),
                new WeatherOutlook(may1, rain, zeros, zeros), List.of());
    }

    @Test
    void lightRainAddsNoPoints() {
        assertTrue(rule.check(rain(5.0, 5.0, 5.0), may1.plusDays(2)).isEmpty());
    }

    @Test
    void rainFrom25mmOver3DaysAdds15() {
        final Optional<RiskFactor> factor = rule.check(rain(10.0, 10.0, 5.0), may1.plusDays(2));
        assertEquals(RainRule.HEAVY_POINTS, factor.orElseThrow().points());
        assertEquals("25.0 mm of rain over 3 days", factor.orElseThrow().description());
    }

    @Test
    void rainFrom50mmOver3DaysAdds25() {
        assertEquals(RainRule.VERY_HEAVY_POINTS, rule.check(rain(20.0, 20.0, 10.0), may1.plusDays(2))
                .orElseThrow().points());
    }

    @Test
    void onlyTheLast3DaysCount() {
        // 40 mm fell on May 1, but May 4 only looks at May 2-4
        assertTrue(rule.check(rain(40.0, 0.0, 0.0, 0.0), may1.plusDays(3)).isEmpty());
    }

    @Test
    void rainAfterTheDayDoesNotCount() {
        assertTrue(rule.check(rain(0.0, 60.0), may1).isEmpty());
    }

    @Test
    void missingRainCountsAsNone() {
        assertTrue(rule.check(rain(Double.NaN, 20.0, Double.NaN), may1.plusDays(2)).isEmpty());
    }
}
