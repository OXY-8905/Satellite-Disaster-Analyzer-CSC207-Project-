package use_case.compare_imagery;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;

import entity.BoundingBox;
import entity.ImageType;
import entity.SatelliteImage;
import use_case.shared.DataUnavailableException;

/**
 * In-memory pictures for tests: each date is filled with copies of a few hand-picked colours.
 * Owner: Youssef.
 */
public class FakeImageryDataAccessObject implements CompareImageryDataAccessInterface {

    private final Map<LocalDate, int[]> patterns = new HashMap<>();
    private int calls;

    /**
     * Makes pictures for a date repeat this pattern of colours across all pixels.
     *
     * @param date    the date
     * @param pattern colours to repeat, e.g. 2 water and 2 land pixels
     * @return this fake
     */
    public FakeImageryDataAccessObject with(LocalDate date, int... pattern) {
        patterns.put(date, pattern.clone());
        return this;
    }

    /**
     * How many pictures were requested.
     *
     * @return the number of getImage calls
     */
    public int getCalls() {
        return calls;
    }

    @Override
    public SatelliteImage getImage(BoundingBox area, ImageType type, LocalDate date, int width, int height) {
        calls++;
        final int[] pattern = patterns.get(date);
        if (pattern == null) {
            throw new DataUnavailableException("no picture for " + date);
        }
        final int[] pixels = new int[width * height];
        for (int i = 0; i < pixels.length; i++) {
            pixels[i] = pattern[i % pattern.length];
        }
        return new SatelliteImage(type, date, area, width, height, pixels);
    }
}
