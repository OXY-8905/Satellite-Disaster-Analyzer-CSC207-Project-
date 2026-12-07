package view;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.util.List;

import org.junit.jupiter.api.Test;

import entity.BoundingBox;

/**
 * Paints the map into an in-memory picture and checks where the markers land. Owner: Hamza.
 */
class MapPanelTest {

  private static final int SIZE = 400;
  private static final BoundingBox AREA = new BoundingBox(51.0, -98.0, 52.0, -97.0);

  private static BufferedImage paint(MapPanel panel) {
    panel.setSize(SIZE, SIZE);
    final BufferedImage image = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_ARGB);
    panel.paint(image.getGraphics());
    return image;
  }

  private static double[] area() {
    return new double[] {AREA.minLat(), AREA.minLon(), AREA.maxLat(), AREA.maxLon()};
  }

  private static boolean isReddish(int argb) {
    final Color color = new Color(argb);
    return color.getRed() > 180 && color.getGreen() < 100 && color.getBlue() < 100;
  }

  private static boolean isBluish(int argb) {
    final Color color = new Color(argb);
    return color.getBlue() > 140 && color.getRed() < 80;
  }

  @Test
  void aFireIsDrawnAtItsPositionInTheMap() {
    final MapPanel panel = new MapPanel();
    // A quarter of the way from the west edge and from the north edge of the area.
    panel.setData(area(), List.<double[]>of(new double[] {51.75, -97.75}), Double.NaN);
    final BufferedImage image = paint(panel);

    // The square map spans 10..390 px, so a quarter of the way in is 10 + 380 / 4 = 105.
    assertTrue(isReddish(image.getRGB(105, 105)));
  }

  @Test
  void theCommunityIsMarkedInTheMiddle() {
    final MapPanel panel = new MapPanel();
    panel.setData(area(), List.of(), Double.NaN);

    assertTrue(isBluish(paint(panel).getRGB(SIZE / 2, SIZE / 2)));
  }

  @Test
  void aFireOutsideTheAreaIsNotDrawn() {
    final MapPanel panel = new MapPanel();
    panel.setData(area(), List.<double[]>of(new double[] {55, -97.5}), Double.NaN);
    final BufferedImage image = paint(panel);

    for (int y = 0; y < SIZE; y++) {
      for (int x = 0; x < SIZE; x++) {
        assertTrue(!isReddish(image.getRGB(x, y)));
      }
    }
  }

  @Test
  void theBackgroundPictureIsDrawnBehindTheMarkers() {
    final BufferedImage background = new BufferedImage(10, 10, BufferedImage.TYPE_INT_ARGB);
    for (int y = 0; y < 10; y++) {
      for (int x = 0; x < 10; x++) {
        background.setRGB(x, y, Color.YELLOW.getRGB());
      }
    }
    final MapPanel panel = new MapPanel();
    panel.setBackgroundImage(background);
    panel.setData(area(), List.of(), Double.NaN);

    assertEquals(Color.YELLOW.getRGB(), paint(panel).getRGB(60, 60));
  }

  @Test
  void anEmptyMapStillPaintsWithoutError() {
    final MapPanel panel = new MapPanel();

    assertEquals(SIZE, paint(panel).getWidth());
  }
}
