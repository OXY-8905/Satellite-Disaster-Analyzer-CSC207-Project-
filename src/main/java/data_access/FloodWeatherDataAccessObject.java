package data_access;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import entity.Community;
import entity.WeatherOutlook;
import use_case.flood_risk.FloodWeatherDataAccessInterface;
import use_case.shared.DataUnavailableException;

/**
 * Rain, snow and temperature from Open-Meteo (no key needed). Owner: Lucas.
 *
 * <p>Weeks that are already over come from the historical archive; a week that reaches today or
 * later comes from the forecast service, which also keeps the past few months. Days are in the
 * community's own time zone.</p>
 */
public class FloodWeatherDataAccessObject implements FloodWeatherDataAccessInterface {

    @Override
    public WeatherOutlook getWeather(Community community, LocalDate from, int days) {
        // TODO Lucas: forecast API for today, historical weather API for past dates
        throw new DataUnavailableException("Weather is not implemented yet");
    }

    /**
     * Reads daily rain, snowfall and high temperature from an Open-Meteo response.
     * Days without a value become NaN.
     *
     * @param json the response body
     * @return the outlook
     * @throws DataUnavailableException if the response has no usable daily weather
     */
    public static WeatherOutlook parseOutlook(String json) {
        try {
            final JSONObject daily = new JSONObject(json).getJSONObject("daily");
            return new WeatherOutlook(LocalDate.parse(daily.getJSONArray("time").getString(0)),
                    values(daily, "precipitation_sum"), values(daily, "snowfall_sum"),
                    values(daily, "temperature_2m_max"));
        } catch (JSONException | DateTimeException | IllegalArgumentException ex) {
            throw new DataUnavailableException("the weather service sent an unexpected response", ex);
        }
    }

    private static List<Double> values(JSONObject daily, String name) {
        final JSONArray array = daily.getJSONArray(name);
        final List<Double> values = new ArrayList<>();
        for (int i = 0; i < array.length(); i++) {
            values.add(array.optDouble(i));
        }
        return values;
    }
}
