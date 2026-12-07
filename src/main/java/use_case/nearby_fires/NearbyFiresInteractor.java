package use_case.nearby_fires;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

import entity.BoundingBox;
import entity.Community;
import entity.FireDetection;
import entity.RiskAssessment;
import entity.risk.FireConditions;
import entity.risk.RiskModel;
import use_case.shared.CommunityProvider;
import use_case.shared.DataUnavailableException;

/**
 * Finds nearby fires, the wind direction and the threat rating. Owner: Hamza.
 */
public class NearbyFiresInteractor implements NearbyFiresInputBoundary {

    private static final int MIN_DAYS = 1;
    private static final int MAX_DAYS = 5;

    private final CommunityProvider communities;
    private final FireDataAccessInterface fireData;
    private final WindDataAccessInterface windData;
    private final RiskModel<FireConditions> model;
    private final NearbyFiresOutputBoundary presenter;

    /**
     * Creates the interactor.
     *
     * @param communities where communities come from
     * @param fireData    satellite fire detections
     * @param windData    wind direction
     * @param model       the wildfire rules
     * @param presenter   receives the result
     */
    public NearbyFiresInteractor(CommunityProvider communities, FireDataAccessInterface fireData,
                                 WindDataAccessInterface windData, RiskModel<FireConditions> model,
                                 NearbyFiresOutputBoundary presenter) {
        this.communities = communities;
        this.fireData = fireData;
        this.windData = windData;
        this.model = model;
        this.presenter = presenter;
    }

    @Override
    public void execute(NearbyFiresInputData input) {
        final Optional<Community> found = communities.findById(input.communityId());
        if (found.isEmpty()) {
            presenter.prepareFailView("Unknown community: " + input.communityId());
            return;
        }
        if (input.radiusKm() <= 0 || Double.isNaN(input.radiusKm())) {
            presenter.prepareFailView("The search radius must be more than 0 km.");
            return;
        }
        if (input.days() < MIN_DAYS || input.days() > MAX_DAYS) {
            presenter.prepareFailView("Choose between " + MIN_DAYS + " and " + MAX_DAYS + " days.");
            return;
        }
        final Community community = found.get();
        final LocalDate day = input.asOf() == null ? LocalDate.now() : input.asOf();

        try {
            final BoundingBox area = community.areaAround(input.radiusKm());
            // The box corners are further away than the radius, so keep only fires inside the circle.
            final List<FireDetection> fires = fireData.findFires(area, day, input.days()).stream()
                .filter(fire -> fire.distanceKmTo(community) <= input.radiusKm())
                .toList();

            double nearestKm = Double.NaN;
            double nearestBearing = Double.NaN;
            final Optional<FireDetection> nearest = fires.stream()
                .min(Comparator.comparingDouble(fire -> fire.distanceKmTo(community)));
            if (nearest.isPresent()) {
                nearestKm = nearest.get().distanceKmTo(community);
                nearestBearing = community.bearingTo(nearest.get().latitude(), nearest.get().longitude());
            }

            final double wind = windFrom(community, day);
            final RiskAssessment assessment = model.assess(community,
                new FireConditions(fires, wind, input.radiusKm()), day);
            presenter.prepareSuccessView(new NearbyFiresOutputData(community.name(), area, fires,
                nearestKm, nearestBearing, wind, assessment));
        } catch (DataUnavailableException ex) {
            presenter.prepareFailView("Fire data is unavailable: " + ex.getMessage());
        }
    }

    /**
     * Wind is a bonus: if it cannot be fetched we still show the fires and rate without the wind
     * rule (NaN tells the rules and the screen that the wind is unknown).
     */
    private double windFrom(Community community, LocalDate day) {
        try {
            return windData.getWindFromDegrees(community, day);
        } catch (DataUnavailableException ex) {
            return Double.NaN;
        }
    }
}
