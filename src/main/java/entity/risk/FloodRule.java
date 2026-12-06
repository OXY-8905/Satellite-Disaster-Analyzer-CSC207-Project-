package entity.risk;

import java.time.LocalDate;
import java.util.Optional;

import entity.RiskFactor;

/**
 * One flood rule, such as "heavy rain over 3 days". Owner: Lucas.
 *
 * <p>{@link FloodRiskModel} adds up the points of every rule that applies. A new rule is a new
 * class, so the model and the interactor do not change (Open/Closed).</p>
 */
@FunctionalInterface
public interface FloodRule {

    /**
     * Checks this rule for one day.
     *
     * @param conditions the forecasts, history and gauge readings
     * @param day        the day being rated
     * @return the reason and its points, or empty if the rule does not apply on that day
     */
    Optional<RiskFactor> check(FloodConditions conditions, LocalDate day);
}
