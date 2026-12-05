package entity;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Past daily river flows at one place, grouped by day of the year,
 * used to tell what is "usual" for this time of year. Owner: Lucas.
 *
 * <p>To get enough samples, {@link #percentileOf} and {@link #median} use every past flow within
 * {@value #WINDOW_DAYS} days of the requested day, wrapping around New Year. Values that are NaN
 * are skipped.</p>
 *
 * @param flowsByDayOfYear for each day of the year (1-366), the flows seen on that day in past years
 */
public record FlowHistory(Map<Integer, List<Double>> flowsByDayOfYear) {

    /** How many days before and after the requested day count as "this time of year". */
    public static final int WINDOW_DAYS = 7;

    private static final int DAYS_IN_YEAR = 366;

    /**
     * Checks the day numbers and keeps a copy of the map and its lists, so later changes to the
     * caller's map cannot change this history.
     *
     * @throws IllegalArgumentException if a key is not between 1 and 366
     */
    public FlowHistory {
        final Map<Integer, List<Double>> copy = new HashMap<>();
        for (Map.Entry<Integer, List<Double>> entry : flowsByDayOfYear.entrySet()) {
            checkDayOfYear(entry.getKey());
            copy.put(entry.getKey(), List.copyOf(entry.getValue()));
        }
        flowsByDayOfYear = Map.copyOf(copy);
    }

    /**
     * Where a flow ranks among past flows for the same time of year.
     * Past flows equal to {@code flowM3s} count as half below and half above.
     *
     * @param dayOfYear 1-366
     * @param flowM3s   the flow to rank
     * @return a percentile from 0 to 100, or NaN if there are no past flows for this time of year
     */
    public double percentileOf(int dayOfYear, double flowM3s) {
        final List<Double> samples = samplesAround(dayOfYear);
        if (samples.isEmpty()) {
            return Double.NaN;
        }
        int below = 0;
        int equal = 0;
        for (double sample : samples) {
            if (sample < flowM3s) {
                below++;
            } else if (sample == flowM3s) {
                equal++;
            }
        }
        return (below + equal / 2.0) / samples.size() * 100;
    }

    /**
     * The typical flow for a day of the year.
     *
     * @param dayOfYear 1-366
     * @return the median past flow in m3/s, or NaN if there are no past flows for this time of year
     */
    public double median(int dayOfYear) {
        final List<Double> samples = samplesAround(dayOfYear);
        if (samples.isEmpty()) {
            return Double.NaN;
        }
        Collections.sort(samples);
        final int middle = samples.size() / 2;
        if (samples.size() % 2 == 1) {
            return samples.get(middle);
        }
        return (samples.get(middle - 1) + samples.get(middle)) / 2;
    }

    private List<Double> samplesAround(int dayOfYear) {
        checkDayOfYear(dayOfYear);
        final List<Double> samples = new ArrayList<>();
        for (int offset = -WINDOW_DAYS; offset <= WINDOW_DAYS; offset++) {
            final int day = Math.floorMod(dayOfYear - 1 + offset, DAYS_IN_YEAR) + 1;
            for (double flow : flowsByDayOfYear.getOrDefault(day, List.of())) {
                if (!Double.isNaN(flow)) {
                    samples.add(flow);
                }
            }
        }
        return samples;
    }

    private static void checkDayOfYear(int dayOfYear) {
        if (dayOfYear < 1 || dayOfYear > DAYS_IN_YEAR) {
            throw new IllegalArgumentException("Day of year must be 1-366, was " + dayOfYear);
        }
    }
}
