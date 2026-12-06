package use_case.compare_imagery;

import java.util.Map;
import java.util.Optional;

import entity.BoundingBox;
import entity.Community;
import entity.Hazard;
import entity.SatelliteImage;
import entity.risk.LandClassifier;
import use_case.shared.CommunityProvider;
import use_case.shared.DataUnavailableException;

/**
 * Compares satellite pictures from two dates. Owner: Youssef.
 *
 * <p>The interactor only knows the {@link LandClassifier} interface (Strategy): it asks the
 * classifier which picture type to fetch and which pixels are affected, so supporting a new
 * hazard means adding a classifier, not changing this class.</p>
 */
public class CompareImageryInteractor implements CompareImageryInputBoundary {

    /** Size of the area shown around the community. */
    public static final double AREA_RADIUS_KM = 25;
    /** Above this share of unusable pixels a figure is flagged as unreliable. */
    public static final double MAX_UNUSABLE = 0.5;
    /** Width and height of each requested picture, in pixels. */
    public static final int IMAGE_SIZE = 512;

    private final CommunityProvider communities;
    private final CompareImageryDataAccessInterface imagery;
    private final Map<Hazard, LandClassifier> classifiers;
    private final CompareImageryOutputBoundary presenter;

    /**
     * Creates the interactor.
     *
     * @param communities where communities come from
     * @param imagery     satellite pictures
     * @param classifiers one classifier per hazard (water for FLOOD, burn scar for WILDFIRE)
     * @param presenter   receives the result
     */
    public CompareImageryInteractor(CommunityProvider communities, CompareImageryDataAccessInterface imagery,
                                    Map<Hazard, LandClassifier> classifiers,
                                    CompareImageryOutputBoundary presenter) {
        this.communities = communities;
        this.imagery = imagery;
        this.classifiers = Map.copyOf(classifiers);
        this.presenter = presenter;
    }

    @Override
    public void execute(CompareImageryInputData input) {
        final Optional<Community> community = communities.findById(input.communityId());
        if (community.isEmpty()) {
            presenter.prepareFailView("Unknown community: " + input.communityId());
            return;
        }
        final LandClassifier classifier = classifiers.get(input.hazard());
        if (classifier == null) {
            presenter.prepareFailView("No classifier for " + input.hazard());
            return;
        }
        if (input.before() == null || input.after() == null) {
            presenter.prepareFailView("Choose both a before date and an after date.");
            return;
        }
        if (!input.before().isBefore(input.after())) {
            presenter.prepareFailView("The before date must be earlier than the after date.");
            return;
        }

        final BoundingBox area = community.get().areaAround(AREA_RADIUS_KM);
        try {
            final SatelliteImage before = imagery.getImage(area, classifier.imageType(), input.before(),
                    IMAGE_SIZE, IMAGE_SIZE);
            final SatelliteImage after = imagery.getImage(area, classifier.imageType(), input.after(),
                    IMAGE_SIZE, IMAGE_SIZE);
            presenter.prepareSuccessView(new CompareImageryOutputData(community.get().name(), before, after,
                    before.affectedFraction(classifier), after.affectedFraction(classifier),
                    before.unusableFraction(classifier) <= MAX_UNUSABLE,
                    after.unusableFraction(classifier) <= MAX_UNUSABLE,
                    input.hazard()));
        } catch (DataUnavailableException ex) {
            presenter.prepareFailView("Could not get the satellite pictures: " + ex.getMessage());
        }
    }
}
