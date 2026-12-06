package entity.risk;

import java.time.LocalDate;
import java.util.Locale;
import java.util.Optional;

import entity.RiskFactor;
import entity.WeatherOutlook;

/**
 * Flood rule: recent snow plus warm days that can melt it into the river. Owner: Lucas.
 *
 * <p>Applies when at least 1 cm of snow fell in the {@value #SNOW_DAYS} days up to the day being
 * rated, and at least {@value #MIN_WARM_DAYS} of the last {@value #WARM_WINDOW_DAYS} days were
 * warmer than 5 degrees C. It adds {@value #POINTS} points.</p>
 */
public class SnowmeltRule implements FloodRule {

    /** How many days back to look for snow. */
    public static final int SNOW_DAYS = 30;
    /** Less snow than this, in centimetres, is ignored. */
    public static final double MIN_SNOW_CM = 1;
    /** How many days back to look for warm days. */
    public static final int WARM_WINDOW_DAYS = 7;
    /** How many warm days are needed. */
    public static final int MIN_WARM_DAYS = 3;
    /** A day warmer than this, in degrees C, is warm. */
    public static final double WARM_C = 5;
    /** Points for snowmelt. */
    public static final int POINTS = 15;

    @Override
    public Optional<RiskFactor> check(FloodConditions conditions, LocalDate day) {
        final WeatherOutlook weather = conditions.weather();
        final double snowCm = weather.snowfallOver(day, SNOW_DAYS);
        final int warmDays = weather.warmDaysOver(day, WARM_WINDOW_DAYS, WARM_C);
        if (snowCm >= MIN_SNOW_CM && warmDays >= MIN_WARM_DAYS) {
            final String description = String.format(Locale.ROOT,
                    "Snowmelt: %.1f cm of snow in the last %d days and %d days warmer than %.0f degrees C",
                    snowCm, SNOW_DAYS, warmDays, WARM_C);
            return Optional.of(new RiskFactor(description, POINTS));
        }
        return Optional.empty();
    }
}
