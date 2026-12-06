package entity.risk;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import entity.FlowForecast;
import entity.FlowHistory;
import entity.RiskFactor;
import entity.WeatherOutlook;

class RiverFlowRuleTest {

    private static final int PAST_YEARS = 100;

    private final LocalDate may3 = LocalDate.of(2022, 5, 3);
    private final RiverFlowRule rule = new RiverFlowRule();

    /** Past flows on May 3 are 1, 2, ..., 100, so a flow of x is higher than about x% of them. */
    private FloodConditions forecastFlow(double flow) {
        final List<Double> past = new ArrayList<>();
        for (int i = 1; i <= PAST_YEARS; i++) {
            past.add((double) i);
        }
        return new FloodConditions(new FlowForecast(may3, List.of(flow)),
                new FlowHistory(Map.of(may3.getDayOfYear(), past)),
                new WeatherOutlook(may3, List.of(0.0), List.of(0.0), List.of(0.0)), List.of());
    }

    @Test
    void usualFlowAddsNoPoints() {
        assertTrue(rule.check(forecastFlow(50.0), may3).isEmpty());
    }

    @Test
    void flowAboveThe90thPercentileAdds25() {
        final Optional<RiskFactor> factor = rule.check(forecastFlow(95.0), may3);
        assertEquals(RiverFlowRule.HIGH_POINTS, factor.orElseThrow().points());
        assertTrue(factor.orElseThrow().description().contains("95 m3/s"));
    }

    @Test
    void flowAboveThe99thPercentileAdds45() {
        assertEquals(RiverFlowRule.VERY_HIGH_POINTS, rule.check(forecastFlow(100.5), may3).orElseThrow().points());
    }

    @Test
    void flowExactlyAtThe90thPercentileAddsNoPoints() {
        // 90 of the 100 past flows are below 90.5, so its percentile is exactly 90
        assertTrue(rule.check(forecastFlow(90.5), may3).isEmpty());
    }

    @Test
    void dayOutsideTheForecastAddsNoPoints() {
        assertTrue(rule.check(forecastFlow(100.5), may3.plusDays(1)).isEmpty());
    }

    @Test
    void noHistoryAddsNoPoints() {
        final FloodConditions noHistory = new FloodConditions(new FlowForecast(may3, List.of(500.0)),
                new FlowHistory(Map.of()),
                new WeatherOutlook(may3, List.of(0.0), List.of(0.0), List.of(0.0)), List.of());
        assertTrue(rule.check(noHistory, may3).isEmpty());
    }
}
