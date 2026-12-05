package entity;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Objects;

/**
 * Daily weather around a community, forecast or historical. Owner: Lucas.
 *
 * <p>All three lists have one value per day, starting at {@code firstDay}. A missing value is
 * stored as {@code Double.NaN}. Missing values never add risk: they count as no rain, no snow and
 * not warm. Days outside the outlook are treated the same way.</p>
 *
 * @param firstDay        date of the first value
 * @param precipitationMm rain and melted snow per day
 * @param snowfallCm      snowfall per day
 * @param maxTempC        daily high temperature
 */
public record WeatherOutlook(LocalDate firstDay, List<Double> precipitationMm,
                             List<Double> snowfallCm, List<Double> maxTempC) {

    /**
     * Checks the values and keeps copies of the lists, so later changes to the caller's lists
     * cannot change this outlook.
     *
     * @throws IllegalArgumentException if there are no days, or the lists have different lengths
     */
    public WeatherOutlook {
        Objects.requireNonNull(firstDay, "firstDay");
        precipitationMm = List.copyOf(precipitationMm);
        snowfallCm = List.copyOf(snowfallCm);
        maxTempC = List.copyOf(maxTempC);
        if (precipitationMm.isEmpty()) {
            throw new IllegalArgumentException("A weather outlook needs at least one day");
        }
        if (snowfallCm.size() != precipitationMm.size() || maxTempC.size() != precipitationMm.size()) {
            throw new IllegalArgumentException("All weather lists must have one value per day");
        }
    }

    /**
     * The date of the last value.
     *
     * @return the last day this outlook covers
     */
    public LocalDate lastDay() {
        return firstDay.plusDays(precipitationMm.size() - 1L);
    }

    /**
     * The largest rain total over any run of consecutive days.
     * If the outlook is shorter than the run, the whole outlook is used.
     *
     * @param days the run length, e.g. 3
     * @return millimetres
     */
    public double maxRainOver(int days) {
        checkDays(days);
        final int runs = Math.max(1, precipitationMm.size() - days + 1);
        double best = 0;
        for (int run = 0; run < runs; run++) {
            best = Math.max(best, rainOver(firstDay.plusDays(run + days - 1L), days));
        }
        return best;
    }

    /**
     * How many days are warm enough to melt snow.
     *
     * @param thresholdC e.g. 5 degrees
     * @return the number of days above the threshold
     */
    public int warmDays(double thresholdC) {
        return warmDaysOver(lastDay(), maxTempC.size(), thresholdC);
    }

    /**
     * Total rain over the days ending on a given day.
     *
     * @param endDay the last day counted
     * @param days   how many days to count, including {@code endDay}
     * @return millimetres
     */
    public double rainOver(LocalDate endDay, int days) {
        return sumOver(precipitationMm, endDay, days);
    }

    /**
     * Total snowfall over the days ending on a given day.
     *
     * @param endDay the last day counted
     * @param days   how many days to count, including {@code endDay}
     * @return centimetres
     */
    public double snowfallOver(LocalDate endDay, int days) {
        return sumOver(snowfallCm, endDay, days);
    }

    /**
     * How many of the days ending on a given day were warmer than a threshold.
     *
     * @param endDay     the last day counted
     * @param days       how many days to count, including {@code endDay}
     * @param thresholdC e.g. 5 degrees
     * @return the number of days above the threshold
     */
    public int warmDaysOver(LocalDate endDay, int days, double thresholdC) {
        checkDays(days);
        int count = 0;
        for (int i = 0; i < days; i++) {
            if (valueOn(maxTempC, endDay.minusDays(i)) > thresholdC) {
                count++;
            }
        }
        return count;
    }

    private double sumOver(List<Double> values, LocalDate endDay, int days) {
        checkDays(days);
        double total = 0;
        for (int i = 0; i < days; i++) {
            final double value = valueOn(values, endDay.minusDays(i));
            if (!Double.isNaN(value)) {
                total += value;
            }
        }
        return total;
    }

    private double valueOn(List<Double> values, LocalDate day) {
        final long index = ChronoUnit.DAYS.between(firstDay, day);
        if (index < 0 || index >= values.size()) {
            return Double.NaN;
        }
        return values.get((int) index);
    }

    private static void checkDays(int days) {
        if (days < 1) {
            throw new IllegalArgumentException("days must be at least 1, was " + days);
        }
    }
}
