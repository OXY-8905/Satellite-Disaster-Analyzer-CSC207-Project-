package data_access;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;

import org.junit.jupiter.api.Test;

import entity.WeatherOutlook;
import use_case.shared.DataUnavailableException;

/**
 * Tests reading the flood weather from saved Open-Meteo responses. Owner: Lucas.
 */
class FloodWeatherDataAccessObjectTest {

    private static final LocalDate MAY_1 = LocalDate.of(2022, 5, 1);
    private static final double DELTA = 1e-9;

    /** Peguis, 28 April to 4 May 2022: heavy rain on 30 April, then wet snow. */
    private static String sample() throws IOException {
        try (InputStream in = FloodWeatherDataAccessObjectTest.class.getResourceAsStream("/weather/peguis_2022.json")) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    void outlookIsReadFromTheResponse() throws IOException {
        final WeatherOutlook outlook = FloodWeatherDataAccessObject.parseOutlook(sample());
        assertEquals(LocalDate.of(2022, 4, 28), outlook.firstDay());
        assertEquals(LocalDate.of(2022, 5, 4), outlook.lastDay());
        assertEquals(38.9, outlook.rainOver(MAY_1, 3), DELTA);
        assertEquals(4.34, outlook.snowfallCm().get(3), DELTA);
        assertEquals(17.2, outlook.maxTempC().get(6), DELTA);
    }

    @Test
    void missingValuesBecomeNaN() {
        final WeatherOutlook outlook = FloodWeatherDataAccessObject.parseOutlook("{\"daily\":{\"time\":"
                + "[\"2022-05-01\"],\"precipitation_sum\":[null],\"snowfall_sum\":[0.0],"
                + "\"temperature_2m_max\":[null]}}");
        assertTrue(Double.isNaN(outlook.precipitationMm().get(0)));
        assertTrue(Double.isNaN(outlook.maxTempC().get(0)));
    }

    @Test
    void unexpectedResponseIsUnavailable() {
        assertThrows(DataUnavailableException.class, () -> FloodWeatherDataAccessObject.parseOutlook("{}"));
    }

    @Test
    void listsOfDifferentLengthsAreUnavailable() {
        assertThrows(DataUnavailableException.class, () -> FloodWeatherDataAccessObject.parseOutlook(
                "{\"daily\":{\"time\":[\"2022-05-01\"],\"precipitation_sum\":[1.0],\"snowfall_sum\":[],"
                        + "\"temperature_2m_max\":[3.0]}}"));
    }
}
