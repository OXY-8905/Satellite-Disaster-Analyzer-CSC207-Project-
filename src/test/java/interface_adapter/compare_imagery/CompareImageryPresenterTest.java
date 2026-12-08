package interface_adapter.compare_imagery;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.LocalDate;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import entity.BoundingBox;
import entity.Hazard;
import entity.ImageType;
import entity.SatelliteImage;
import interface_adapter.ViewModel;
import use_case.compare_imagery.CompareImageryOutputData;

/**
 * Captions and summary text for the comparison screen. Owner: Youssef.
 */
class CompareImageryPresenterTest {

    private static final BoundingBox AREA = new BoundingBox(51, -98, 52, -97);
    private static final SatelliteImage BEFORE = new SatelliteImage(ImageType.FALSE_COLOUR,
            LocalDate.of(2022, 4, 20), AREA, 2, 1, new int[] {1, 2});
    private static final SatelliteImage AFTER = new SatelliteImage(ImageType.FALSE_COLOUR,
            LocalDate.of(2022, 5, 2), AREA, 2, 1, new int[] {3, 4});

    private ViewModel<CompareImageryState> viewModel;
    private CompareImageryPresenter presenter;
    private int notifications;

    @BeforeEach
    void setUp() {
        viewModel = new ViewModel<>("compare imagery");
        viewModel.setState(new CompareImageryState());
        viewModel.addPropertyChangeListener(event -> notifications++);
        presenter = new CompareImageryPresenter(viewModel);
    }

    private static CompareImageryOutputData output(double before, double after, boolean afterReliable,
                                                   Hazard hazard) {
        return new CompareImageryOutputData("Peguis First Nation", BEFORE, AFTER, before, after,
                true, afterReliable, hazard);
    }

    @Test
    void copiesPicturesAndWritesCaptions() {
        presenter.prepareSuccessView(output(0.03, 0.14, true, Hazard.FLOOD));
        final CompareImageryState state = viewModel.getState();

        assertEquals(2, state.getImageWidth());
        assertEquals(1, state.getImageHeight());
        assertArrayEquals(new int[] {1, 2}, state.getBeforePixels());
        assertArrayEquals(new int[] {3, 4}, state.getAfterPixels());
        assertEquals("20 Apr 2022: 3% water", state.getBeforeCaption());
        assertEquals("2 May 2022: 14% water", state.getAfterCaption());
        assertEquals("Water cover rose from 3% to 14% near Peguis First Nation.", state.getChangeSummary());
        assertEquals("", state.getError());
        assertEquals(1, notifications);
    }

    @Test
    void cloudyPictureIsMarkedInCaptionAndSummary() {
        presenter.prepareSuccessView(output(0.03, 0.14, false, Hazard.FLOOD));
        final CompareImageryState state = viewModel.getState();

        assertEquals("2 May 2022: 14% water (mostly cloud!)", state.getAfterCaption());
        assertEquals("Water cover rose from 3% to 14% near Peguis First Nation."
                + " Cloud hides much of the area, so treat this as a rough guide.", state.getChangeSummary());
    }

    @Test
    void wildfireTalksAboutBurnedLand() {
        presenter.prepareSuccessView(output(0.20, 0.05, true, Hazard.WILDFIRE));

        assertEquals("20 Apr 2022: 20% burned land", viewModel.getState().getBeforeCaption());
        assertEquals("Burned land cover fell from 20% to 5% near Peguis First Nation.",
                viewModel.getState().getChangeSummary());
    }

    @Test
    void sameRoundedShareSaysItStayed() {
        presenter.prepareSuccessView(output(0.101, 0.098, true, Hazard.FLOOD));

        assertEquals("Water cover stayed at about 10% near Peguis First Nation.",
                viewModel.getState().getChangeSummary());
    }

    @Test
    void successClearsAnEarlierError() {
        presenter.prepareFailView("boom");
        presenter.prepareSuccessView(output(0, 0, true, Hazard.FLOOD));

        assertEquals("", viewModel.getState().getError());
    }

    @Test
    void failViewSetsError() {
        presenter.prepareFailView("No picture for 2022-05-02");

        assertEquals("No picture for 2022-05-02", viewModel.getState().getError());
        assertEquals(1, notifications);
    }
}
