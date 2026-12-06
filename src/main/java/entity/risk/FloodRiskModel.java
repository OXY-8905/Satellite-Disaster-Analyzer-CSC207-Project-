package entity.risk;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import entity.Community;
import entity.Hazard;
import entity.RiskAssessment;
import entity.RiskFactor;

/**
 * Flood rules (Strategy). Owner: Lucas.
 *
 * <p>Checks each {@link FloodRule} for one day and adds up the points of every rule that applies.
 * The default rules are {@link RiverFlowRule}, {@link RainRule}, {@link SnowmeltRule} and
 * {@link GaugeRiseRule}. Adding a rule means writing a new {@code FloodRule} class; this class
 * does not change (Open/Closed).</p>
 */
public class FloodRiskModel implements RiskModel<FloodConditions> {

    private final List<FloodRule> rules;

    /**
     * Creates the model with the four default rules.
     */
    public FloodRiskModel() {
        this(List.of(new RiverFlowRule(), new RainRule(), new SnowmeltRule(), new GaugeRiseRule()));
    }

    /**
     * Creates the model with chosen rules, for example in tests.
     *
     * @param rules the rules to check, in the order their reasons are listed
     */
    public FloodRiskModel(List<FloodRule> rules) {
        this.rules = List.copyOf(rules);
    }

    @Override
    public RiskAssessment assess(Community community, FloodConditions conditions, LocalDate day) {
        final List<RiskFactor> factors = new ArrayList<>();
        for (FloodRule rule : rules) {
            rule.check(conditions, day).ifPresent(factors::add);
        }
        return new RiskAssessment(community, Hazard.FLOOD, day, factors);
    }
}
