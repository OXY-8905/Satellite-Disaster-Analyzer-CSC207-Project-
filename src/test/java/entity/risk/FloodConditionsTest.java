package entity.risk;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import entity.FlowForecast;
import entity.FlowHistory;
import entity.GaugeReading;
import entity.WeatherOutlook;

class FloodConditionsTest {

    private final LocalDate may1 = LocalDate.of(2022, 5, 1);
    private final FlowForecast forecast = new FlowForecast(may1, List.of(100.0));
    private final FlowHistory history = new FlowHistory(Map.of());
    private final WeatherOutlook weather = new WeatherOutlook(may1, List.of(0.0), List.of(0.0), List.of(0.0));

    @Test
    void rejectsMissingForecast() {
        assertThrows(NullPointerException.class, () -> new FloodConditions(null, history, weather, List.of()));
    }

    @Test
    void rejectsMissingHistory() {
        assertThrows(NullPointerException.class, () -> new FloodConditions(forecast, null, weather, List.of()));
    }

    @Test
    void rejectsMissingWeather() {
        assertThrows(NullPointerException.class, () -> new FloodConditions(forecast, history, null, List.of()));
    }

    @Test
    void changingTheOriginalReadingsDoesNotChangeTheConditions() {
        final List<GaugeReading> readings = new ArrayList<>();
        readings.add(new GaugeReading("05SD005", may1.atStartOfDay(), 1.0, Double.NaN));
        final FloodConditions conditions = new FloodConditions(forecast, history, weather, readings);
        readings.add(new GaugeReading("05SD005", LocalDateTime.of(2022, 5, 2, 0, 0), 2.0, Double.NaN));
        assertEquals(1, conditions.gaugeReadings().size());
    }
}
