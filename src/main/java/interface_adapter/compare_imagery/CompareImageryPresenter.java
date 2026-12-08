package interface_adapter.compare_imagery;

import java.time.format.DateTimeFormatter;
import java.util.Locale;

import entity.Hazard;
import entity.SatelliteImage;
import interface_adapter.ViewModel;
import use_case.compare_imagery.CompareImageryOutputBoundary;
import use_case.compare_imagery.CompareImageryOutputData;

/**
 * Formats the comparison for display. Owner: Youssef.
 */
public class CompareImageryPresenter implements CompareImageryOutputBoundary {

    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);
    private static final int PERCENT = 100;

    private final ViewModel<CompareImageryState> viewModel;

    /**
     * Creates the presenter.
     *
     * @param viewModel the comparison view model
     */
    public CompareImageryPresenter(ViewModel<CompareImageryState> viewModel) {
        this.viewModel = viewModel;
    }

    @Override
    public void prepareSuccessView(CompareImageryOutputData output) {
        final CompareImageryState state = viewModel.getState();
        state.setError("");
        state.setImageWidth(output.before().getWidth());
        state.setImageHeight(output.before().getHeight());
        state.setBeforePixels(output.before().getPixels());
        state.setAfterPixels(output.after().getPixels());

        final String what = affectedWord(output.hazard());
        state.setBeforeCaption(caption(output.before(), output.beforeFraction(), output.beforeReliable(), what));
        state.setAfterCaption(caption(output.after(), output.afterFraction(), output.afterReliable(), what));
        state.setChangeSummary(summary(output, what));
        viewModel.firePropertyChange();
    }

    @Override
    public void prepareFailView(String error) {
        viewModel.getState().setError(error);
        viewModel.firePropertyChange();
    }

    /**
     * The word for the affected land, e.g. "water".
     *
     * @param hazard the hazard measured
     * @return a short noun phrase
     */
    static String affectedWord(Hazard hazard) {
        if (hazard == Hazard.WILDFIRE) {
            return "burned land";
        }
        return "water";
    }

    /**
     * A fraction as a whole percentage, e.g. "14%".
     *
     * @param fraction from 0 to 1
     * @return the percentage text
     */
    static String percent(double fraction) {
        return Math.round(fraction * PERCENT) + "%";
    }

    private static String caption(SatelliteImage image, double fraction, boolean reliable, String what) {
        final String text = image.getDate().format(DATE_FORMAT) + ": " + percent(fraction) + " " + what;
        if (reliable) {
            return text;
        }
        return text + " (mostly cloud!)";
    }

    private static String summary(CompareImageryOutputData output, String what) {
        final String before = percent(output.beforeFraction());
        final String after = percent(output.afterFraction());
        final String subject = Character.toUpperCase(what.charAt(0)) + what.substring(1);
        final String text;
        if (before.equals(after)) {
            text = subject + " cover stayed at about " + before + " near " + output.communityName() + ".";
        } else if (output.afterFraction() > output.beforeFraction()) {
            text = subject + " cover rose from " + before + " to " + after + " near " + output.communityName() + ".";
        } else {
            text = subject + " cover fell from " + before + " to " + after + " near " + output.communityName() + ".";
        }
        if (output.beforeReliable() && output.afterReliable()) {
            return text;
        }
        return text + " Cloud hides much of the area, so treat this as a rough guide.";
    }
}
