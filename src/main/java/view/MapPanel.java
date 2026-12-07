package view;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Stroke;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;

import javax.swing.JPanel;

import entity.BoundingBox;

/**
 * Draws a map picture with markers on top. Owner: Hamza.
 *
 * <p>In the plain latitude/longitude projection, entity.BoundingBox.toPixel converts
 * a position to a pixel, so no map library is needed. The searched area is a square, so the map is
 * drawn as a square in the middle of the panel. Without a background picture a plain grid is drawn;
 * call {@link #setBackgroundImage} to put a satellite or map picture behind the markers.</p>
 */
public class MapPanel extends JPanel {

    private static final int PREFERRED_WIDTH = 640;
    private static final int PREFERRED_HEIGHT = 480;
    private static final int MARGIN = 10;
    private static final int GRID_LINES = 4;
    private static final int FIRE_RADIUS = 5;
    private static final int COMMUNITY_RADIUS = 7;
    private static final int ARROW_LENGTH = 60;
    private static final int ARROW_HEAD = 10;
    private static final double ARROW_HEAD_ANGLE_DEG = 150;
    private static final double HALF_TURN_DEG = 180;
    private static final int AREA_VALUES = 4;
    private static final int TEXT_GAP = 6;
    private static final float DASH = 6f;
    private static final Color LAND = new Color(0xEAF1E4);
    private static final Color GRID = new Color(0xC9D6C0);
    private static final Color FIRE = new Color(0xDD, 0x22, 0x22, 200);

    private double[] area = new double[0];
    private List<double[]> firePoints = new ArrayList<>();
    private double windFromDeg = Double.NaN;
    private BufferedImage backgroundImage;

    /** Creates an empty map. */
    public MapPanel() {
        setPreferredSize(new Dimension(PREFERRED_WIDTH, PREFERRED_HEIGHT));
        setBackground(Color.LIGHT_GRAY);
        setName("mapPanel");
    }

    /**
     * Sets what to draw. Call {@code repaint()} afterwards.
     *
     * @param newArea       {minLat, minLon, maxLat, maxLon} of the searched area, or empty for none
     * @param newFirePoints {latitude, longitude} per fire
     * @param newWindFromDeg direction the wind blows FROM, or NaN if unknown
     */
    public void setData(double[] newArea, List<double[]> newFirePoints, double newWindFromDeg) {
        this.area = newArea.clone();
        this.firePoints = new ArrayList<>(newFirePoints);
        this.windFromDeg = newWindFromDeg;
    }

    /**
     * Sets an optional picture of the searched area to draw behind the markers.
     *
     * @param image a picture covering exactly the searched area, or null for the plain grid
     */
    public void setBackgroundImage(BufferedImage image) {
        this.backgroundImage = image;
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        super.paintComponent(graphics);
        final Graphics2D g = (Graphics2D) graphics.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            final int size = Math.min(getWidth(), getHeight()) - 2 * MARGIN;
            if (size <= 0) {
                return;
            }
            final int left = (getWidth() - size) / 2;
            final int top = (getHeight() - size) / 2;
            if (area.length != AREA_VALUES) {
                g.setColor(Color.DARK_GRAY);
                g.drawString("Pick a community and press \"Check for fires\".", left + MARGIN, top + MARGIN * 2);
                return;
            }
            drawBackground(g, left, top, size);
            drawSearchRadius(g, left, top, size);
            drawFires(g, left, top, size);
            drawCommunity(g, left + size / 2, top + size / 2);
            drawWind(g, left, top, size);
        } finally {
            g.dispose();
        }
    }

    private void drawBackground(Graphics2D g, int left, int top, int size) {
        if (backgroundImage != null) {
            g.drawImage(backgroundImage, left, top, size, size, null);
        } else {
            g.setColor(LAND);
            g.fillRect(left, top, size, size);
            g.setColor(GRID);
            for (int i = 1; i < GRID_LINES; i++) {
                final int offset = size * i / GRID_LINES;
                g.drawLine(left + offset, top, left + offset, top + size);
                g.drawLine(left, top + offset, left + size, top + offset);
            }
        }
        g.setColor(Color.DARK_GRAY);
        g.drawRect(left, top, size, size);
        g.drawString("N", left + size / 2 - TEXT_GAP / 2, top + MARGIN + TEXT_GAP);
    }

    /** The box edge is exactly the search radius from the centre, so the inscribed circle is the radius. */
    private void drawSearchRadius(Graphics2D g, int left, int top, int size) {
        final Stroke old = g.getStroke();
        g.setColor(Color.GRAY);
        g.setStroke(new BasicStroke(1f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, DASH,
            new float[] {DASH}, 0f));
        g.drawOval(left, top, size, size);
        g.setStroke(old);
    }

    private void drawFires(Graphics2D g, int left, int top, int size) {
        final BoundingBox box = new BoundingBox(area[0], area[1], area[2], area[AREA_VALUES - 1]);
        g.setColor(FIRE);
        for (double[] point : firePoints) {
            if (!box.contains(point[0], point[1])) {
                continue;
            }
            final int[] pixel = box.toPixel(point[0], point[1], size, size);
            g.fillOval(left + pixel[0] - FIRE_RADIUS, top + pixel[1] - FIRE_RADIUS,
                2 * FIRE_RADIUS, 2 * FIRE_RADIUS);
        }
    }

    private void drawCommunity(Graphics2D g, int x, int y) {
        g.setColor(Color.WHITE);
        g.fillOval(x - COMMUNITY_RADIUS - 2, y - COMMUNITY_RADIUS - 2,
            2 * COMMUNITY_RADIUS + 4, 2 * COMMUNITY_RADIUS + 4);
        g.setColor(new Color(0x1F, 0x4E, 0xA8));
        g.fillOval(x - COMMUNITY_RADIUS, y - COMMUNITY_RADIUS, 2 * COMMUNITY_RADIUS, 2 * COMMUNITY_RADIUS);
    }

    /** An arrow in the top-left corner pointing the way the wind blows, with a label. */
    private void drawWind(Graphics2D g, int left, int top, int size) {
        final String label;
        if (Double.isNaN(windFromDeg)) {
            label = "Wind unknown";
        } else {
            label = "Wind from " + Math.round(windFromDeg) + "\u00B0";
        }
        final FontMetrics metrics = g.getFontMetrics();
        final int cx = left + MARGIN + ARROW_LENGTH / 2 + TEXT_GAP;
        final int cy = top + MARGIN * 3 + ARROW_LENGTH / 2;
        g.setColor(Color.BLACK);
        g.drawString(label, left + MARGIN + TEXT_GAP, top + MARGIN * 2 + metrics.getAscent() / 2);
        if (Double.isNaN(windFromDeg)) {
            return;
        }
        // The wind blows TOWARD the opposite of the direction it comes from. 0 degrees points up.
        final double toward = Math.toRadians(windFromDeg + HALF_TURN_DEG);
        final double dx = Math.sin(toward);
        final double dy = -Math.cos(toward);
        final double half = ARROW_LENGTH / 2.0;
        final int tailX = (int) Math.round(cx - dx * half);
        final int tailY = (int) Math.round(cy - dy * half);
        final int headX = (int) Math.round(cx + dx * half);
        final int headY = (int) Math.round(cy + dy * half);
        g.setStroke(new BasicStroke(2f));
        g.drawLine(tailX, tailY, headX, headY);
        for (int side : new int[] {-1, 1}) {
            final double wing = toward + Math.toRadians(side * ARROW_HEAD_ANGLE_DEG);
            g.drawLine(headX, headY,
                (int) Math.round(headX + Math.sin(wing) * ARROW_HEAD),
                (int) Math.round(headY - Math.cos(wing) * ARROW_HEAD));
        }
    }
}

