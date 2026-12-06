package entity.risk;

import java.time.LocalDate;
import java.util.Locale;
import java.util.Optional;

import entity.RiskFactor;

/**
 * Flood rule: heavy rain over the {@value #DAYS} days up to and including the day being rated.
 * Owner: Lucas.
 *
 * <p>25 mm or more adds {@value #HEAVY_POINTS} points; 50 mm or more adds
 * {@value #VERY_HEAVY_POINTS} instead. Days without a value count as no rain.</p>
 */
public class RainRule implements FloodRule {

    /** How many days of rain are added up. */
    public static final int DAYS = 3;
    /** Rain from this many millimetres counts as heavy. */
    public static final double HEAVY_MM = 25;
    /** Rain from this many millimetres counts as very heavy. */
    public static final double VERY_HEAVY_MM = 50;
    /** Points for heavy rain. */
    public static final int HEAVY_POINTS = 15;
    /** Points for very heavy rain. */
    public static final int VERY_HEAVY_POINTS = 25;

    @Override
    public Optional<RiskFactor> check(FloodConditions conditions, LocalDate day) {
        final double rainMm = conditions.weather().rainOver(day, DAYS);
        if (rainMm >= VERY_HEAVY_MM) {
            return Optional.of(factor(rainMm, VERY_HEAVY_POINTS));
        }
        if (rainMm >= HEAVY_MM) {
            return Optional.of(factor(rainMm, HEAVY_POINTS));
        }
        return Optional.empty();
    }

    private static RiskFactor factor(double rainMm, int points) {
        final String description = String.format(Locale.ROOT, "%.1f mm of rain over %d days", rainMm, DAYS);
        return new RiskFactor(description, points);
    }
}
