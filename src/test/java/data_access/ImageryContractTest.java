package data_access;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;

import entity.BoundingBox;
import entity.ImageType;
import entity.SatelliteImage;
import use_case.compare_imagery.CompareImageryDataAccessInterface;
import use_case.shared.DataUnavailableException;

/**
 * The contract every picture source must meet (Liskov substitution). Owner: Youssef.
 *
 * <p>Each implementation gets a subclass that says how to build it with a picture for
 * {@link #KNOWN} and none for {@link #MISSING}. Because the GIBS source, the caching
 * decorator and the test fake all pass the same tests, the interactor can use any of them.</p>
 */
abstract class ImageryContractTest {

    static final LocalDate KNOWN = LocalDate.of(2022, 5, 2);
    static final LocalDate MISSING = LocalDate.of(2022, 5, 3);
    static final BoundingBox AREA = BoundingBox.around(51.330, -97.570, 25);
    static final int WIDTH = 8;
    static final int HEIGHT = 4;
    /** The colour every pixel of the known picture has. */
    static final int COLOUR = 0xFF102040;

    /**
     * A source with a picture for KNOWN (every pixel {@link #COLOUR}) and none for MISSING.
     *
     * @return the source under test
     */
    abstract CompareImageryDataAccessInterface createSource();

    @Test
    void returnsPictureOfTheRequestedSizeTypeDateAndArea() {
        final SatelliteImage image = createSource().getImage(AREA, ImageType.FALSE_COLOUR, KNOWN, WIDTH, HEIGHT);

        assertEquals(WIDTH, image.getWidth());
        assertEquals(HEIGHT, image.getHeight());
        assertEquals(ImageType.FALSE_COLOUR, image.getType());
        assertEquals(KNOWN, image.getDate());
        assertEquals(AREA, image.getArea());
        assertEquals(WIDTH * HEIGHT, image.getPixels().length);
    }

    @Test
    void keepsPixelColoursExactly() {
        final SatelliteImage image = createSource().getImage(AREA, ImageType.FALSE_COLOUR, KNOWN, WIDTH, HEIGHT);

        for (final int pixel : image.getPixels()) {
            assertEquals(COLOUR, pixel);
        }
    }

    @Test
    void sameRequestTwiceGivesSamePixels() {
        final CompareImageryDataAccessInterface source = createSource();
        final SatelliteImage first = source.getImage(AREA, ImageType.FALSE_COLOUR, KNOWN, WIDTH, HEIGHT);
        final SatelliteImage second = source.getImage(AREA, ImageType.FALSE_COLOUR, KNOWN, WIDTH, HEIGHT);

        assertEquals(first.getWidth(), second.getWidth());
        assertEquals(java.util.Arrays.toString(first.getPixels()), java.util.Arrays.toString(second.getPixels()));
    }

    @Test
    void missingPictureThrowsDataUnavailable() {
        final CompareImageryDataAccessInterface source = createSource();

        assertThrows(DataUnavailableException.class,
                () -> source.getImage(AREA, ImageType.FALSE_COLOUR, MISSING, WIDTH, HEIGHT));
    }
}
