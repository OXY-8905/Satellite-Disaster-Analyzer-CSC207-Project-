package entity.risk;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import entity.FlowForecast;
import entity.FlowHistory;
import entity.GaugeReading;
import entity.RiskFactor;
import entity.WeatherOutlook;

class GaugeRiseRuleTest {

    private static final String STATION = "05SD005";

    private final LocalDate may1 = LocalDate.of(2022, 5, 1);
    private final GaugeRiseRule rule = new GaugeRiseRule();

    private FloodConditions readings(GaugeReading... readings) {
        return new FloodConditions(new FlowForecast(may1, List.of(100.0)), new FlowHistory(Map.of()),
                new WeatherOutlook(may1, List.of(0.0), List.of(0.0), List.of(0.0)), List.of(readings));
    }

    /** A reading taken a number of hours after midnight on May 1. */
    private GaugeReading level(int hoursAfterMay1, double metres) {
        final LocalDateTime time = may1.atStartOfDay().plusHours(hoursAfterMay1);
        return new GaugeReading(STATION, time, metres, Double.NaN);
    }

    @Test
    void noGaugeAddsNoPoints() {
        assertTrue(rule.check(readings(), may1).isEmpty());
    }

    @Test
    void riseOfMoreThan30cmIn48HoursAdds15() {
        final Optional<RiskFactor> factor = rule.check(readings(level(0, 1.0), level(24, 1.2), level(48, 1.5)),
                may1.plusDays(2));
        assertEquals(GaugeRiseRule.POINTS, factor.orElseThrow().points());
        assertTrue(factor.orElseThrow().description().contains(STATION));
        assertTrue(factor.orElseThrow().description().contains("0.50 m"));
    }

    @Test
    void smallRiseAddsNoPoints() {
        assertTrue(rule.check(readings(level(0, 1.0), level(24, 1.29)), may1.plusDays(1)).isEmpty());
    }

    @Test
    void fallingLevelAddsNoPoints() {
        assertTrue(rule.check(readings(level(0, 2.0), level(24, 1.5)), may1.plusDays(1)).isEmpty());
    }

    @Test
    void riseSpreadOverMoreThan48HoursAddsNoPoints() {
        // Rose 0.4 m in total, but only 0.2 m in the 48 hours before the newest reading
        assertTrue(rule.check(readings(level(0, 1.0), level(60, 1.2), level(72, 1.4)), may1.plusDays(3))
                .isEmpty());
    }

    @Test
    void readingsAfterTheDayAreIgnored() {
        final FloodConditions conditions = readings(level(6, 1.0), level(30, 2.0));
        assertTrue(rule.check(conditions, may1).isEmpty());
        assertEquals(GaugeRiseRule.POINTS, rule.check(conditions, may1.plusDays(1)).orElseThrow().points());
    }

    @Test
    void laterDaysUseTheNewestReading() {
        final FloodConditions conditions = readings(level(0, 1.0), level(24, 1.5));
        assertEquals(GaugeRiseRule.POINTS, rule.check(conditions, may1.plusDays(5)).orElseThrow().points());
    }

    @Test
    void readingsCanComeInAnyOrder() {
        assertEquals(GaugeRiseRule.POINTS, rule.check(readings(level(24, 1.5), level(0, 1.0)), may1.plusDays(1))
                .orElseThrow().points());
    }

    @Test
    void readingsWithoutALevelAreSkipped() {
        assertEquals(GaugeRiseRule.POINTS,
                rule.check(readings(level(0, 1.0), level(24, 1.5), level(30, Double.NaN)), may1.plusDays(1))
                        .orElseThrow().points());
    }
}
