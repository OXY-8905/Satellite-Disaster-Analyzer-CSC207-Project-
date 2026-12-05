package entity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;

class WeatherOutlookTest {

    private final LocalDate apr28 = LocalDate.of(2022, 4, 28);
    private final LocalDate may1 = LocalDate.of(2022, 5, 1);

    /** Apr 28 to May 2: a wet spell from Apr 29 to May 1, snow early, warming up late. */
    private final WeatherOutlook outlook = new WeatherOutlook(apr28,
            List.of(2.0, 20.0, 15.0, 25.0, 0.0),
            List.of(5.0, 3.0, 0.0, 0.0, 0.0),
            List.of(1.0, 4.0, 6.0, 8.0, 5.0));

    @Test
    void lastDayIsFirstDayPlusLength() {
        assertEquals(LocalDate.of(2022, 5, 2), outlook.lastDay());
    }

    @Test
    void rainOverSumsTheDaysEndingOnThatDay() {
        assertEquals(60.0, outlook.rainOver(may1, 3), 1e-9);
        assertEquals(25.0, outlook.rainOver(may1, 1), 1e-9);
    }

    @Test
    void daysBeforeTheOutlookCountAsNoRain() {
        assertEquals(22.0, outlook.rainOver(LocalDate.of(2022, 4, 29), 5), 1e-9);
    }

    @Test
    void maxRainOverFindsTheWettestRun() {
        assertEquals(60.0, outlook.maxRainOver(3), 1e-9);
        assertEquals(40.0, outlook.maxRainOver(2), 1e-9);
    }

    @Test
    void runLongerThanTheOutlookUsesEveryDay() {
        assertEquals(62.0, outlook.maxRainOver(10), 1e-9);
    }

    @Test
    void snowfallOverSumsTheDaysEndingOnThatDay() {
        assertEquals(8.0, outlook.snowfallOver(may1, 4), 1e-9);
        assertEquals(0.0, outlook.snowfallOver(may1, 2), 1e-9);
    }

    @Test
    void warmDaysCountsOnlyDaysAboveTheThreshold() {
        // 6 and 8 are above 5; exactly 5 is not
        assertEquals(2, outlook.warmDays(5.0));
    }

    @Test
    void warmDaysOverLooksOnlyAtThoseDays() {
        assertEquals(1, outlook.warmDaysOver(LocalDate.of(2022, 4, 30), 3, 5.0));
    }

    @Test
    void missingValuesNeverAddRisk() {
        final WeatherOutlook gaps = new WeatherOutlook(may1,
                List.of(Double.NaN, 10.0),
                List.of(Double.NaN, 1.0),
                List.of(Double.NaN, 9.0));
        assertEquals(10.0, gaps.rainOver(LocalDate.of(2022, 5, 2), 2), 1e-9);
        assertEquals(1.0, gaps.snowfallOver(LocalDate.of(2022, 5, 2), 2), 1e-9);
        assertEquals(1, gaps.warmDays(5.0));
    }

    @Test
    void rejectsListsOfDifferentLengths() {
        assertThrows(IllegalArgumentException.class,
                () -> new WeatherOutlook(may1, List.of(1.0, 2.0), List.of(0.0), List.of(5.0, 6.0)));
    }

    @Test
    void rejectsEmptyOutlook() {
        assertThrows(IllegalArgumentException.class,
                () -> new WeatherOutlook(may1, List.of(), List.of(), List.of()));
    }

    @Test
    void rejectsRunShorterThanOneDay() {
        assertThrows(IllegalArgumentException.class, () -> outlook.rainOver(may1, 0));
        assertThrows(IllegalArgumentException.class, () -> outlook.maxRainOver(0));
    }
}
