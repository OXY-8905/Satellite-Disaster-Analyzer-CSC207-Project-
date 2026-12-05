package entity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

class FlowHistoryTest {

    /** Day 121 is May 1 in a normal year. */
    private static final int MAY_1 = 121;

    private final FlowHistory history = new FlowHistory(Map.of(MAY_1, List.of(10.0, 20.0, 30.0, 40.0)));

    @Test
    void flowAboveEveryPastFlowIs100() {
        assertEquals(100.0, history.percentileOf(MAY_1, 124.0), 1e-9);
    }

    @Test
    void flowBelowEveryPastFlowIs0() {
        assertEquals(0.0, history.percentileOf(MAY_1, 5.0), 1e-9);
    }

    @Test
    void flowInTheMiddleIs50() {
        assertEquals(50.0, history.percentileOf(MAY_1, 25.0), 1e-9);
    }

    @Test
    void equalPastFlowsCountHalf() {
        // 10 is below, 20 is equal (counts half): (1 + 0.5) / 4 = 37.5%
        assertEquals(37.5, history.percentileOf(MAY_1, 20.0), 1e-9);
    }

    @Test
    void medianOfEvenCountAveragesTheMiddleTwo() {
        assertEquals(25.0, history.median(MAY_1), 1e-9);
    }

    @Test
    void medianOfOddCountIsTheMiddleValue() {
        final FlowHistory odd = new FlowHistory(Map.of(MAY_1, List.of(30.0, 10.0, 20.0)));
        assertEquals(20.0, odd.median(MAY_1), 1e-9);
    }

    @Test
    void nearbyDaysCountAsTheSameTimeOfYear() {
        final FlowHistory spread = new FlowHistory(Map.of(
                MAY_1 - FlowHistory.WINDOW_DAYS, List.of(10.0),
                MAY_1 + FlowHistory.WINDOW_DAYS, List.of(30.0)));
        assertEquals(20.0, spread.median(MAY_1), 1e-9);
    }

    @Test
    void daysOutsideTheWindowAreIgnored() {
        final FlowHistory spread = new FlowHistory(Map.of(
                MAY_1, List.of(10.0),
                MAY_1 + FlowHistory.WINDOW_DAYS + 1, List.of(500.0)));
        assertEquals(10.0, spread.median(MAY_1), 1e-9);
    }

    @Test
    void windowWrapsAroundNewYear() {
        final FlowHistory winter = new FlowHistory(Map.of(365, List.of(8.0)));
        assertEquals(8.0, winter.median(2), 1e-9);
    }

    @Test
    void noPastFlowsGivesNaN() {
        assertTrue(Double.isNaN(history.median(200)));
        assertTrue(Double.isNaN(history.percentileOf(200, 50.0)));
    }

    @Test
    void missingPastValuesAreSkipped() {
        final FlowHistory gaps = new FlowHistory(Map.of(MAY_1, List.of(10.0, Double.NaN, 30.0)));
        assertEquals(20.0, gaps.median(MAY_1), 1e-9);
    }

    @Test
    void rejectsDayOutsideTheYear() {
        assertThrows(IllegalArgumentException.class, () -> history.median(0));
        assertThrows(IllegalArgumentException.class, () -> history.percentileOf(367, 10.0));
        assertThrows(IllegalArgumentException.class, () -> new FlowHistory(Map.of(400, List.of(1.0))));
    }

    @Test
    void changingTheOriginalMapDoesNotChangeTheHistory() {
        final List<Double> flows = new ArrayList<>(List.of(10.0));
        final Map<Integer, List<Double>> map = new HashMap<>(Map.of(MAY_1, flows));
        final FlowHistory copy = new FlowHistory(map);
        flows.add(1000.0);
        map.put(MAY_1 + 1, List.of(1000.0));
        assertEquals(10.0, copy.median(MAY_1), 1e-9);
    }
}
