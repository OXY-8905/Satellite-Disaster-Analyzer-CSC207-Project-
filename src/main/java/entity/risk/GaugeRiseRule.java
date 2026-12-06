package entity.risk;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import entity.GaugeReading;
import entity.RiskFactor;

/**
 * Flood rule: the water level at the nearest river gauge rose quickly. Owner: Lucas.
 *
 * <p>Takes the newest reading up to the end of the day being rated and the lowest level in the
 * {@value #WINDOW_HOURS} hours before it. A rise of more than 0.3 m adds {@value #POINTS} points.
 * Readings without a water level are skipped. With no gauge readings the rule never applies.</p>
 */
public class GaugeRiseRule implements FloodRule {

    /** How many hours back to look for the lowest level. */
    public static final int WINDOW_HOURS = 48;
    /** A rise of more than this many metres counts. */
    public static final double RISE_M = 0.3;
    /** Points for a fast rise. */
    public static final int POINTS = 15;

    @Override
    public Optional<RiskFactor> check(FloodConditions conditions, LocalDate day) {
        final List<GaugeReading> readings = conditions.gaugeReadings();
        final Optional<GaugeReading> newest = newestBefore(readings, day.plusDays(1).atStartOfDay());
        if (newest.isEmpty()) {
            return Optional.empty();
        }
        final GaugeReading latest = newest.get();
        final double rise = latest.waterLevelM() - lowestLevelBefore(readings, latest);
        if (rise > RISE_M) {
            final String description = String.format(Locale.ROOT,
                    "Water level at river gauge %s rose %.2f m in the last %d hours",
                    latest.stationId(), rise, WINDOW_HOURS);
            return Optional.of(new RiskFactor(description, POINTS));
        }
        return Optional.empty();
    }

    private static Optional<GaugeReading> newestBefore(List<GaugeReading> readings, LocalDateTime end) {
        GaugeReading newest = null;
        for (GaugeReading reading : readings) {
            final boolean usable = !Double.isNaN(reading.waterLevelM()) && reading.time().isBefore(end);
            if (usable && (newest == null || reading.time().isAfter(newest.time()))) {
                newest = reading;
            }
        }
        return Optional.ofNullable(newest);
    }

    private static double lowestLevelBefore(List<GaugeReading> readings, GaugeReading latest) {
        final LocalDateTime windowStart = latest.time().minusHours(WINDOW_HOURS);
        double lowest = latest.waterLevelM();
        for (GaugeReading reading : readings) {
            final boolean inWindow = !reading.time().isBefore(windowStart) && !reading.time().isAfter(latest.time());
            if (inWindow && reading.waterLevelM() < lowest) {
                lowest = reading.waterLevelM();
            }
        }
        return lowest;
    }
}
