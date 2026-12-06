package entity.risk;

import java.time.LocalDate;
import java.util.Locale;
import java.util.Optional;

import entity.RiskFactor;

/**
 * Flood rule: the forecast river flow is unusually high for the time of year. Owner: Lucas.
 *
 * <p>Flow above the 90th percentile of past flows for that time of year adds
 * {@value #HIGH_POINTS} points; above the 99th percentile it adds {@value #VERY_HIGH_POINTS}
 * instead. A missing forecast or history value is NaN, and NaN never passes a comparison, so
 * missing data adds no points.</p>
 */
public class RiverFlowRule implements FloodRule {

    /** Flow above this percentile counts as high. */
    public static final double HIGH_PERCENTILE = 90;
    /** Flow above this percentile counts as very high. */
    public static final double VERY_HIGH_PERCENTILE = 99;
    /** Points for high flow. */
    public static final int HIGH_POINTS = 25;
    /** Points for very high flow. */
    public static final int VERY_HIGH_POINTS = 45;

    @Override
    public Optional<RiskFactor> check(FloodConditions conditions, LocalDate day) {
        final double flow = conditions.forecast().flowOn(day);
        final double percentile = conditions.history().percentileOf(day.getDayOfYear(), flow);
        if (percentile > VERY_HIGH_PERCENTILE) {
            return Optional.of(factor(flow, VERY_HIGH_PERCENTILE, VERY_HIGH_POINTS));
        }
        if (percentile > HIGH_PERCENTILE) {
            return Optional.of(factor(flow, HIGH_PERCENTILE, HIGH_POINTS));
        }
        return Optional.empty();
    }

    private static RiskFactor factor(double flow, double percentile, int points) {
        final String description = String.format(Locale.ROOT,
                "Forecast river flow of %.0f m3/s is higher than %.0f%% of past flows for this time of year",
                flow, percentile);
        return new RiskFactor(description, points);
    }
}
