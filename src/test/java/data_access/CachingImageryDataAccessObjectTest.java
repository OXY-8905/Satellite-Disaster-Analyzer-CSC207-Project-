package data_access;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import entity.ImageType;
import entity.SatelliteImage;
import use_case.compare_imagery.CompareImageryDataAccessInterface;
import use_case.compare_imagery.FakeImageryDataAccessObject;
import use_case.shared.DataUnavailableException;

/**
 * The caching decorator: it meets the shared contract and also avoids repeat downloads. Owner: Youssef.
 */
class CachingImageryDataAccessObjectTest extends ImageryContractTest {

    private Path folder;
    private FakeImageryDataAccessObject fake;

    @BeforeEach
    void setUp() {
        try {
            folder = Files.createTempDirectory("northwatch-cache-test").resolve("images");
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
        fake = new FakeImageryDataAccessObject().with(KNOWN, COLOUR);
    }

    @Override
    CompareImageryDataAccessInterface createSource() {
        return new CachingImageryDataAccessObject(fake, folder);
    }

    private long cachedFiles() throws IOException {
        if (!Files.isDirectory(folder)) {
            return 0;
        }
        try (Stream<Path> files = Files.list(folder)) {
            return files.filter(f -> f.toString().endsWith(".png")).count();
        }
    }

    @Test
    void secondRequestComesFromDisk() throws IOException {
        final CompareImageryDataAccessInterface cache = createSource();
        cache.getImage(AREA, ImageType.FALSE_COLOUR, KNOWN, WIDTH, HEIGHT);
        cache.getImage(AREA, ImageType.FALSE_COLOUR, KNOWN, WIDTH, HEIGHT);

        assertEquals(1, fake.getCalls());
        assertEquals(1, cachedFiles());
    }

    @Test
    void cacheSurvivesRestartAndWorksOffline() {
        createSource().getImage(AREA, ImageType.FALSE_COLOUR, KNOWN, WIDTH, HEIGHT);
        // A new decorator over a source that has no pictures at all, like having no internet.
        final CompareImageryDataAccessInterface offline = new CachingImageryDataAccessObject(
                new FakeImageryDataAccessObject(), folder);

        final SatelliteImage image = offline.getImage(AREA, ImageType.FALSE_COLOUR, KNOWN, WIDTH, HEIGHT);

        assertEquals(COLOUR, image.getPixels()[0]);
    }

    @Test
    void differentSizeIsADifferentCacheEntry() {
        final CompareImageryDataAccessInterface cache = createSource();
        cache.getImage(AREA, ImageType.FALSE_COLOUR, KNOWN, WIDTH, HEIGHT);
        cache.getImage(AREA, ImageType.FALSE_COLOUR, KNOWN, HEIGHT, WIDTH);

        assertEquals(2, fake.getCalls());
    }

    @Test
    void failuresAreNotCached() throws IOException {
        final CompareImageryDataAccessInterface cache = createSource();

        assertThrows(DataUnavailableException.class,
                () -> cache.getImage(AREA, ImageType.FALSE_COLOUR, MISSING, WIDTH, HEIGHT));
        assertEquals(0, cachedFiles());
    }

    @Test
    void damagedCacheFileIsFetchedAgain() throws IOException {
        Files.createDirectories(folder);
        final Path file = folder.resolve(CachingImageryDataAccessObject.fileName(AREA, ImageType.FALSE_COLOUR,
                KNOWN, WIDTH, HEIGHT));
        Files.writeString(file, "not a png");

        final SatelliteImage image = createSource().getImage(AREA, ImageType.FALSE_COLOUR, KNOWN, WIDTH, HEIGHT);

        assertEquals(COLOUR, image.getPixels()[0]);
        assertEquals(1, fake.getCalls());
    }

    @Test
    void fileNameDependsOnEveryPartOfTheRequest() {
        final String name = CachingImageryDataAccessObject.fileName(AREA, ImageType.FALSE_COLOUR, KNOWN, 8, 4);

        assertTrue(name.startsWith("FALSE_COLOUR_2022-05-02_"));
        assertTrue(name.endsWith("_8x4.png"));
        assertFalse(name.equals(CachingImageryDataAccessObject.fileName(AREA, ImageType.NATURAL_COLOUR,
                KNOWN, 8, 4)));
    }
}
