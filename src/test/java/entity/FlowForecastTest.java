package entity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

class FlowForecastTest {

    private final LocalDate may1 = LocalDate.of(2022, 5, 1);
    private final FlowForecast forecast = new FlowForecast(may1, List.of(73.0, 98.0, 124.0, 110.0));

    @Test
    void peakIsHighestFlow() {
        assertEquals(124.0, forecast.peak(), 1e-9);
    }

    @Test
    void peakDayIsDateOfHighestFlow() {
        assertEquals(LocalDate.of(2022, 5, 3), forecast.peakDay());
    }

    @Test
    void tieGoesToEarlierDay() {
        final FlowForecast tied = new FlowForecast(may1, List.of(50.0, 80.0, 80.0));
        assertEquals(LocalDate.of(2022, 5, 2), tied.peakDay());
    }

    @Test
    void missingDaysAreSkippedByPeak() {
        final FlowForecast gaps = new FlowForecast(may1, List.of(Double.NaN, 40.0, Double.NaN));
        assertEquals(40.0, gaps.peak(), 1e-9);
        assertEquals(LocalDate.of(2022, 5, 2), gaps.peakDay());
    }

    @Test
    void flowOnReturnsThatDaysValue() {
        assertEquals(73.0, forecast.flowOn(may1), 1e-9);
        assertEquals(110.0, forecast.flowOn(LocalDate.of(2022, 5, 4)), 1e-9);
    }

    @Test
    void flowOnOutsideForecastIsNaN() {
        assertTrue(Double.isNaN(forecast.flowOn(LocalDate.of(2022, 4, 30))));
        assertTrue(Double.isNaN(forecast.flowOn(LocalDate.of(2022, 5, 5))));
    }

    @Test
    void rejectsEmptyForecast() {
        assertThrows(IllegalArgumentException.class, () -> new FlowForecast(may1, List.of()));
    }

    @Test
    void rejectsForecastWithNoKnownValues() {
        assertThrows(IllegalArgumentException.class,
                () -> new FlowForecast(may1, List.of(Double.NaN, Double.NaN)));
    }

    @Test
    void changingTheOriginalListDoesNotChangeTheForecast() {
        final List<Double> flows = new ArrayList<>(List.of(10.0, 20.0));
        final FlowForecast copy = new FlowForecast(may1, flows);
        flows.set(1, 999.0);
        assertEquals(20.0, copy.peak(), 1e-9);
    }
}

