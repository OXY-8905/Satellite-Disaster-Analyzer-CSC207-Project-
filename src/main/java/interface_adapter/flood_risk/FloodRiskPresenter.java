package interface_adapter.flood_risk;

import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import entity.RiskAssessment;
import entity.RiskFactor;
import entity.RiskLevel;
import interface_adapter.ViewModel;
import use_case.flood_risk.FloodRiskOutputBoundary;
import use_case.flood_risk.FloodRiskOutputData;

/**
 * Formats the flood rating for display. Owner: Lucas.
 *
 * <p>Every result gets a fresh {@link FloodRiskState}, so an error never leaves an older
 * rating on the screen.</p>
 */
public class FloodRiskPresenter implements FloodRiskOutputBoundary {

    /** Shown when the week has no flood warning signs. */
    public static final String CALM_WEEK = "No signs of flooding in the next 7 days";
    /** Shown when the rating could not use river gauge readings. */
    public static final String NO_GAUGE_NOTE = "No river gauge readings nearby, so this rating uses forecasts only";

    private static final DateTimeFormatter DAY_FORMAT = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH);

    private final ViewModel<FloodRiskState> viewModel;

    /**
     * Creates the presenter.
     *
     * @param viewModel the flood risk view model
     */
    public FloodRiskPresenter(ViewModel<FloodRiskState> viewModel) {
        this.viewModel = viewModel;
    }

    @Override
    public void prepareSuccessView(FloodRiskOutputData output) {
        final RiskAssessment highest = highestDay(output.dailyRatings());
        final FloodRiskState state = new FloodRiskState();
        state.setHeading(output.communityName());
        state.setOverallLevel(levelLabel(highest.getLevel()));
        state.setDailyLevels(dailyLabels(output.dailyRatings()));
        state.setReasons(reasons(highest));
        state.setForecastFlow(new ArrayList<>(output.forecastFlow()));
        state.setUsualFlow(new ArrayList<>(output.usualFlow()));
        state.setNote(output.usedGauge() ? "" : NO_GAUGE_NOTE);
        viewModel.setState(state);
        viewModel.firePropertyChange();
    }

    @Override
    public void prepareFailView(String error) {
        final FloodRiskState state = new FloodRiskState();
        state.setError(error);
        viewModel.setState(state);
        viewModel.firePropertyChange();
    }

    /** The day with the highest score; the earliest one if several tie. */
    private static RiskAssessment highestDay(List<RiskAssessment> ratings) {
        RiskAssessment highest = ratings.get(0);
        for (RiskAssessment rating : ratings) {
            if (rating.getScore() > highest.getScore()) {
                highest = rating;
            }
        }
        return highest;
    }

    private static List<String> dailyLabels(List<RiskAssessment> ratings) {
        final List<String> labels = new ArrayList<>();
        for (RiskAssessment rating : ratings) {
            labels.add(DAY_FORMAT.format(rating.getAsOf()) + ": " + levelLabel(rating.getLevel()));
        }
        return labels;
    }

    private static List<String> reasons(RiskAssessment highest) {
        final List<String> lines = new ArrayList<>();
        for (RiskFactor factor : highest.getFactors()) {
            lines.add(factor.description() + " (+" + factor.points() + " points)");
        }
        if (lines.isEmpty()) {
            lines.add(CALM_WEEK);
        }
        return lines;
    }

    /** Turns HIGH into High. */
    private static String levelLabel(RiskLevel level) {
        final String name = level.name();
        return name.charAt(0) + name.substring(1).toLowerCase(Locale.ROOT);
    }
}
