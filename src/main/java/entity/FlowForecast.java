package entity;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Objects;

/**
 * Forecast daily river flow at one place. Owner: Lucas.
 *
 * <p>A day the forecast has no value for is stored as {@code Double.NaN}.</p>
 *
 * @param firstDay       the date of the first value
 * @param dailyFlowM3s   expected flow for each day, in cubic metres per second
 */
public record FlowForecast(LocalDate firstDay, List<Double> dailyFlowM3s) {

    /**
     * Checks the values and keeps a copy of the list, so later changes to the caller's list
     * cannot change this forecast.
     *
     * @throws IllegalArgumentException if there are no days, or no day has a value
     */
    public FlowForecast {
        Objects.requireNonNull(firstDay, "firstDay");
        dailyFlowM3s = List.copyOf(dailyFlowM3s);
        if (dailyFlowM3s.stream().allMatch(flow -> Double.isNaN(flow))) {
            throw new IllegalArgumentException("A flow forecast needs at least one known value");
        }
    }

    /**
     * The highest forecast flow. Days without a value are skipped.
     *
     * @return the peak flow in m3/s
     */
    public double peak() {
        return dailyFlowM3s.get(peakIndex());
    }

    /**
     * The date of the highest forecast flow. If two days tie, the earlier one wins.
     *
     * @return the peak date
     */
    public LocalDate peakDay() {
        return firstDay.plusDays(peakIndex());
    }

    /**
     * The forecast flow on one day.
     *
     * @param day the date
     * @return flow in m3/s, or NaN if the forecast has no value for that day
     */
    public double flowOn(LocalDate day) {
        final long index = ChronoUnit.DAYS.between(firstDay, day);
        if (index < 0 || index >= dailyFlowM3s.size()) {
            return Double.NaN;
        }
        return dailyFlowM3s.get((int) index);
    }

    private int peakIndex() {
        int best = -1;
        for (int i = 0; i < dailyFlowM3s.size(); i++) {
            final double flow = dailyFlowM3s.get(i);
            if (!Double.isNaN(flow) && (best < 0 || flow > dailyFlowM3s.get(best))) {
                best = i;
            }
        }
        return best;
    }
}

