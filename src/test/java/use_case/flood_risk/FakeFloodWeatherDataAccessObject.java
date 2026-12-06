package use_case.flood_risk;

import java.time.LocalDate;

import entity.Community;
import entity.WeatherOutlook;
import use_case.shared.DataUnavailableException;

/**
 * Weather for tests: returns a hand-made outlook, or pretends the service is down. Owner: Lucas.
 */
public class FakeFloodWeatherDataAccessObject implements FloodWeatherDataAccessInterface {

    private WeatherOutlook weather;
    private boolean down;

    /** Sets the outlook to return. */
    public FakeFloodWeatherDataAccessObject withWeather(WeatherOutlook newWeather) {
        weather = newWeather;
        return this;
    }

    /** Makes every call fail. */
    public FakeFloodWeatherDataAccessObject serviceDown() {
        down = true;
        return this;
    }

    @Override
    public WeatherOutlook getWeather(Community community, LocalDate from, int days) {
        if (down) {
            throw new DataUnavailableException("the weather service is down");
        }
        return weather;
    }
}
