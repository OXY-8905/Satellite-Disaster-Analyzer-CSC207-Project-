package interface_adapter.nearby_fires;

import java.util.ArrayList;
import java.util.List;

import entity.BoundingBox;
import entity.FireDetection;
import entity.RiskFactor;
import entity.RiskLevel;
import interface_adapter.ViewModel;
import use_case.nearby_fires.NearbyFiresOutputBoundary;
import use_case.nearby_fires.NearbyFiresOutputData;

/**
 * Formats nearby fires for display. Owner: Hamza.
 */
public class NearbyFiresPresenter implements NearbyFiresOutputBoundary {

    private static final String[] COMPASS = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};
    private static final double DEGREES_PER_POINT = 45;

    private final ViewModel<NearbyFiresState> viewModel;

    /**
     * Creates the presenter.
     *
     * @param viewModel the wildfire view model
     */
    public NearbyFiresPresenter(ViewModel<NearbyFiresState> viewModel) {
        this.viewModel = viewModel;
    }

    @Override
    public void prepareSuccessView(NearbyFiresOutputData output) {
        final NearbyFiresState state = viewModel.getState();
        state.setError("");
        state.setSummary(summary(output));
        state.setLevel(levelLabel(output.assessment().getLevel()));
        state.setReasons(reasons(output));
        state.setFirePoints(firePoints(output.fires()));
        state.setWindFromDeg(output.windFromDeg());
        final BoundingBox area = output.area();
        state.setArea(new double[] {area.minLat(), area.minLon(), area.maxLat(), area.maxLon()});
        viewModel.firePropertyChange();
    }

    @Override
    public void prepareFailView(String error) {
        viewModel.getState().setError(error);
        viewModel.firePropertyChange();
    }

    private static String summary(NearbyFiresOutputData output) {
        final int count = output.fires().size();
        if (count == 0) {
            return "No fires found";
        }
        return count + (count == 1 ? " fire" : " fires") + ", nearest " + Math.round(output.nearestKm())
            + " km " + compass(output.nearestBearingDeg());
    }

    private static List<String> reasons(NearbyFiresOutputData output) {
        final List<String> lines = new ArrayList<>();
        if (output.assessment().getFactors().isEmpty()) {
            lines.add("No fire detections near the community");
        }
        for (RiskFactor factor : output.assessment().getFactors()) {
            lines.add(factor.points() > 0
                ? factor.description() + " (+" + factor.points() + " points)"
                : factor.description());
        }
        if (Double.isNaN(output.windFromDeg())) {
            lines.add("Wind direction is unavailable, so wind was not rated");
        }
        return lines;
    }

    private static List<double[]> firePoints(List<FireDetection> fires) {
        final List<double[]> points = new ArrayList<>();
        for (FireDetection fire : fires) {
            points.add(new double[] {fire.latitude(), fire.longitude()});
        }
        return points;
    }

    private static String levelLabel(RiskLevel level) {
        final String name = level.name();
        return name.charAt(0) + name.substring(1).toLowerCase();
    }

    /** Turns degrees clockwise from north into N, NE, E, SE, S, SW, W or NW. */
    static String compass(double degrees) {
        final int index = (int) Math.round(degrees / DEGREES_PER_POINT) % COMPASS.length;
        return COMPASS[index];
    }
}
