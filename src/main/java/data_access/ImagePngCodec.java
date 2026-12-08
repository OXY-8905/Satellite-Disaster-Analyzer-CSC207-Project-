package data_access;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.time.LocalDate;

import javax.imageio.ImageIO;

import entity.BoundingBox;
import entity.ImageType;
import entity.SatelliteImage;
import use_case.shared.DataUnavailableException;

/**
 * Converts between PNG files and {@link SatelliteImage}s. Owner: Youssef.
 *
 * <p>ImageIO and BufferedImage stay in the data access layer, so entities and use cases have
 * no java.awt imports. Both the GIBS source and the disk cache use this class, so a cached
 * picture decodes exactly like a fresh one.</p>
 */
public final class ImagePngCodec {

    private ImagePngCodec() {
    }

    /**
     * Decodes PNG bytes into a picture.
     *
     * @param png  the PNG file contents
     * @param type picture type
     * @param date the date it shows
     * @param area the area it covers
     * @return the picture
     * @throws DataUnavailableException if the bytes are not a readable image
     */
    public static SatelliteImage decode(byte[] png, ImageType type, LocalDate date, BoundingBox area) {
        try {
            return read(new ByteArrayInputStream(png), type, date, area);
        } catch (IOException ex) {
            throw new DataUnavailableException("the satellite picture could not be read", ex);
        }
    }

    /**
     * Reads a picture from a stream.
     *
     * @param in   the PNG data
     * @param type picture type
     * @param date the date it shows
     * @param area the area it covers
     * @return the picture
     * @throws IOException if the data cannot be read
     * @throws DataUnavailableException if the data is not an image
     */
    public static SatelliteImage read(InputStream in, ImageType type, LocalDate date, BoundingBox area)
            throws IOException {
        final BufferedImage image = ImageIO.read(in);
        if (image == null) {
            throw new DataUnavailableException("the satellite service did not send a picture");
        }
        final int width = image.getWidth();
        final int height = image.getHeight();
        final int[] pixels = image.getRGB(0, 0, width, height, null, 0, width);
        return new SatelliteImage(type, date, area, width, height, pixels);
    }

    /**
     * Writes a picture as PNG, keeping transparency.
     *
     * @param image the picture
     * @param out   where to write
     * @throws IOException if writing fails
     */
    public static void write(SatelliteImage image, OutputStream out) throws IOException {
        final BufferedImage buffered = new BufferedImage(image.getWidth(), image.getHeight(),
                BufferedImage.TYPE_INT_ARGB);
        buffered.setRGB(0, 0, image.getWidth(), image.getHeight(), image.getPixels(), 0, image.getWidth());
        ImageIO.write(buffered, "png", out);
    }
}
