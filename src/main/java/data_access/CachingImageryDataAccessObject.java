package data_access;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDate;
import java.util.Locale;

import entity.BoundingBox;
import entity.ImageType;
import entity.SatelliteImage;
import use_case.compare_imagery.CompareImageryDataAccessInterface;
import use_case.shared.DataUnavailableException;

/**
 * Decorator: saves each picture to disk the first time and reuses it afterwards,
 * so repeated views are fast and work offline. Owner: Youssef.
 *
 * <p>It implements the same interface as the source it wraps and behaves the same way
 * (Liskov), so the interactor cannot tell whether a picture came from the cache.
 * The cache is best effort: if a file cannot be read or written, the picture is fetched
 * from the source as normal.</p>
 */
public class CachingImageryDataAccessObject implements CompareImageryDataAccessInterface {

    private final CompareImageryDataAccessInterface source;
    private final Path cacheFolder;

    /**
     * Creates the decorator.
     *
     * @param source      where to fetch pictures that are not cached yet
     * @param cacheFolder e.g. ~/.northwatch/cache/images
     */
    public CachingImageryDataAccessObject(CompareImageryDataAccessInterface source, Path cacheFolder) {
        this.source = source;
        this.cacheFolder = cacheFolder;
    }

    @Override
    public SatelliteImage getImage(BoundingBox area, ImageType type, LocalDate date, int width, int height) {
        final Path file = cacheFolder.resolve(fileName(area, type, date, width, height));
        if (Files.isRegularFile(file)) {
            try (InputStream in = Files.newInputStream(file)) {
                return ImagePngCodec.read(in, type, date, area);
            } catch (IOException | DataUnavailableException ex) {
                // A damaged cache file: fall through and fetch the picture again.
            }
        }
        final SatelliteImage image = source.getImage(area, type, date, width, height);
        save(image, file);
        return image;
    }

    /**
     * The cache file name for one request, e.g. FALSE_COLOUR_2022-05-02_51.10540_-97.92921_..._512x512.png.
     *
     * @param area   the area
     * @param type   picture type
     * @param date   the date
     * @param width  pixels across
     * @param height pixels down
     * @return a file name that is the same only for identical requests
     */
    static String fileName(BoundingBox area, ImageType type, LocalDate date, int width, int height) {
        return String.format(Locale.ROOT, "%s_%s_%.5f_%.5f_%.5f_%.5f_%dx%d.png", type, date,
                area.minLat(), area.minLon(), area.maxLat(), area.maxLon(), width, height);
    }

    private void save(SatelliteImage image, Path file) {
        try {
            Files.createDirectories(cacheFolder);
            // Write to a temporary file first so a crash never leaves half a PNG in the cache.
            final Path temp = Files.createTempFile(cacheFolder, "download", ".tmp");
            try (OutputStream out = Files.newOutputStream(temp)) {
                ImagePngCodec.write(image, out);
            }
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException ex) {
            // Caching is optional; the picture was still fetched successfully.
        }
    }
}
