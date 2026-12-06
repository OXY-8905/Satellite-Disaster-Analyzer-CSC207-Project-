package use_case.compare_imagery;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import data_access.DemoCommunityProvider;
import entity.Hazard;
import entity.ImageType;
import entity.risk.BurnScarClassifier;
import entity.risk.WaterClassifier;

/**
 * Tests for story 4. Owner: Youssef.
 *
 * <p>Uses a fake picture source with repeating colour patterns, the demo communities and a
 * presenter that records what it receives.</p>
 */
class CompareImageryInteractorTest {

    private static final int WATER = 0xFF102040;
    private static final int LAND = 0xFF40A040;
    private static final int BURN = 0xFFA04020;
    private static final int CLOUD = 0xFFE0F0F0;
    private static final LocalDate BEFORE = LocalDate.of(2022, 4, 20);
    private static final LocalDate AFTER = LocalDate.of(2022, 5, 10);
    private static final double DELTA = 1e-9;

    private FakeImageryDataAccessObject imagery;
    private RecordingPresenter presenter;
    private CompareImageryInteractor interactor;

    @BeforeEach
    void setUp() {
        imagery = new FakeImageryDataAccessObject();
        presenter = new RecordingPresenter();
        interactor = new CompareImageryInteractor(new DemoCommunityProvider(), imagery,
                Map.of(Hazard.FLOOD, new WaterClassifier(), Hazard.WILDFIRE, new BurnScarClassifier()), presenter);
    }

    @Test
    void reportsAffectedShareForBothDates() {
        imagery.with(BEFORE, WATER, LAND, LAND, LAND).with(AFTER, WATER, WATER, LAND, LAND);

        interactor.execute(new CompareImageryInputData("peguis-fn-mb", Hazard.FLOOD, BEFORE, AFTER));

        assertNull(presenter.error);
        assertEquals("Peguis First Nation", presenter.output.communityName());
        assertEquals(0.25, presenter.output.beforeFraction(), DELTA);
        assertEquals(0.5, presenter.output.afterFraction(), DELTA);
        assertTrue(presenter.output.beforeReliable());
        assertTrue(presenter.output.afterReliable());
        assertEquals(Hazard.FLOOD, presenter.output.hazard());
        assertEquals(ImageType.FALSE_COLOUR, presenter.output.before().getType());
        assertEquals(CompareImageryInteractor.IMAGE_SIZE, presenter.output.after().getWidth());
    }

    @Test
    void wildfireUsesTheBurnScarClassifier() {
        imagery.with(BEFORE, LAND, LAND, LAND, LAND).with(AFTER, BURN, BURN, BURN, LAND);

        interactor.execute(new CompareImageryInputData("jasper-ab", Hazard.WILDFIRE, BEFORE, AFTER));

        assertEquals(0.0, presenter.output.beforeFraction(), DELTA);
        assertEquals(0.75, presenter.output.afterFraction(), DELTA);
        assertEquals(Hazard.WILDFIRE, presenter.output.hazard());
    }

    @Test
    void cloudyPictureIsFlaggedUnreliable() {
        // Three of four pixels are cloud: 75% unusable, above the 50% limit.
        imagery.with(BEFORE, WATER, LAND, LAND, LAND).with(AFTER, CLOUD, CLOUD, CLOUD, WATER);

        interactor.execute(new CompareImageryInputData("peguis-fn-mb", Hazard.FLOOD, BEFORE, AFTER));

        assertTrue(presenter.output.beforeReliable());
        assertFalse(presenter.output.afterReliable());
        // Cloud is left out: the one pixel that can be seen is water.
        assertEquals(1.0, presenter.output.afterFraction(), DELTA);
    }

    @Test
    void halfCloudIsStillReliable() {
        imagery.with(BEFORE, CLOUD, LAND).with(AFTER, CLOUD, WATER);

        interactor.execute(new CompareImageryInputData("peguis-fn-mb", Hazard.FLOOD, BEFORE, AFTER));

        assertTrue(presenter.output.beforeReliable());
        assertTrue(presenter.output.afterReliable());
    }

    @Test
    void missingPictureShowsError() {
        imagery.with(BEFORE, LAND);

        interactor.execute(new CompareImageryInputData("peguis-fn-mb", Hazard.FLOOD, BEFORE, AFTER));

        assertNull(presenter.output);
        assertTrue(presenter.error.contains("no picture for " + AFTER), presenter.error);
    }

    @Test
    void unknownCommunityShowsError() {
        interactor.execute(new CompareImageryInputData("nowhere", Hazard.FLOOD, BEFORE, AFTER));

        assertEquals("Unknown community: nowhere", presenter.error);
        assertEquals(0, imagery.getCalls());
    }

    @Test
    void datesInWrongOrderShowErrorWithoutFetching() {
        interactor.execute(new CompareImageryInputData("peguis-fn-mb", Hazard.FLOOD, AFTER, BEFORE));

        assertEquals("The before date must be earlier than the after date.", presenter.error);
        assertEquals(0, imagery.getCalls());
    }

    @Test
    void sameDateTwiceShowsError() {
        interactor.execute(new CompareImageryInputData("peguis-fn-mb", Hazard.FLOOD, BEFORE, BEFORE));

        assertEquals("The before date must be earlier than the after date.", presenter.error);
    }

    @Test
    void missingDateShowsError() {
        interactor.execute(new CompareImageryInputData("peguis-fn-mb", Hazard.FLOOD, null, AFTER));

        assertEquals("Choose both a before date and an after date.", presenter.error);
    }

    @Test
    void hazardWithoutClassifierShowsError() {
        final CompareImageryInteractor floodOnly = new CompareImageryInteractor(new DemoCommunityProvider(),
                imagery, Map.of(Hazard.FLOOD, new WaterClassifier()), presenter);

        floodOnly.execute(new CompareImageryInputData("jasper-ab", Hazard.WILDFIRE, BEFORE, AFTER));

        assertEquals("No classifier for WILDFIRE", presenter.error);
    }

    /** Remembers the last result or error. */
    private static final class RecordingPresenter implements CompareImageryOutputBoundary {
        private CompareImageryOutputData output;
        private String error;

        @Override
        public void prepareSuccessView(CompareImageryOutputData data) {
            output = data;
        }

        @Override
        public void prepareFailView(String message) {
            error = message;
        }
    }
}
