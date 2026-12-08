package view;

import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.Image;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.beans.PropertyChangeEvent;
import java.beans.PropertyChangeListener;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;

import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;

import interface_adapter.ViewModel;
import interface_adapter.compare_imagery.CompareImageryController;
import interface_adapter.compare_imagery.CompareImageryState;

/**
 * Two satellite pictures side by side with the affected share of land. Owner: Youssef.
 */
public class ImageCompareView extends JPanel implements PropertyChangeListener {

    private static final int DATE_COLUMNS = 10;
    /** Largest size a picture is drawn at, in screen pixels. */
    private static final int DISPLAY_SIZE = 480;
    private static final int MARKER_RADIUS = 9;
    private static final float MARKER_WIDTH = 3f;
    private static final Color MARKER_COLOUR = new Color(255, 230, 0);

    private final ViewModel<CompareImageryState> viewModel;
    private final JComboBox<String> communityBox = new JComboBox<>();
    private final JComboBox<String> hazardBox = new JComboBox<>(new String[] {"FLOOD", "WILDFIRE"});
    private final JTextField beforeField = new JTextField("2022-04-20", DATE_COLUMNS);
    private final JTextField afterField = new JTextField("2022-05-10", DATE_COLUMNS);
    private final JButton compareButton = new JButton("Compare");
    private final JLabel beforeLabel = pictureLabel("Before");
    private final JLabel afterLabel = pictureLabel("After");
    private final JLabel summaryLabel = new JLabel(" ");
    private CompareImageryController controller;

    /**
     * Creates the view.
     *
     * @param viewModel the comparison view model
     */
    public ImageCompareView(ViewModel<CompareImageryState> viewModel) {
        super(new BorderLayout());
        this.viewModel = viewModel;

        final JPanel top = new JPanel();
        top.add(new JLabel("Community:"));
        top.add(communityBox);
        top.add(hazardBox);
        top.add(new JLabel("Before:"));
        top.add(beforeField);
        top.add(new JLabel("After:"));
        top.add(afterField);
        top.add(compareButton);

        final JPanel pictures = new JPanel(new GridLayout(1, 2));
        pictures.add(beforeLabel);
        pictures.add(afterLabel);

        add(top, BorderLayout.NORTH);
        add(pictures, BorderLayout.CENTER);
        add(summaryLabel, BorderLayout.SOUTH);

        compareButton.addActionListener(event -> compare());
        viewModel.addPropertyChangeListener(this);
    }

    public void setController(CompareImageryController controller) {
        this.controller = controller;
    }

    /**
     * Fills the community drop-down.
     *
     * @param communityIds ids from the community provider
     */
    public void setCommunityChoices(List<String> communityIds) {
        communityBox.removeAllItems();
        communityIds.forEach(communityBox::addItem);
    }

    @Override
    public void propertyChange(PropertyChangeEvent event) {
        SwingUtilities.invokeLater(() -> {
            final CompareImageryState state = viewModel.getState();
            if (!state.getError().isEmpty()) {
                summaryLabel.setText(state.getError());
                return;
            }
            showPicture(beforeLabel, state.getBeforePixels(), state, state.getBeforeCaption(), "Before");
            showPicture(afterLabel, state.getAfterPixels(), state, state.getAfterCaption(), "After");
            summaryLabel.setText(state.getChangeSummary());
        });
    }

    /** Checks the dates, then asks the controller for the pictures without freezing the window. */
    private void compare() {
        if (controller == null || communityBox.getSelectedItem() == null) {
            summaryLabel.setText("Choose a community first.");
            return;
        }
        final LocalDate before;
        final LocalDate after;
        try {
            before = LocalDate.parse(beforeField.getText().trim());
            after = LocalDate.parse(afterField.getText().trim());
        } catch (DateTimeParseException ex) {
            summaryLabel.setText("Enter dates as YYYY-MM-DD, for example 2022-05-10.");
            return;
        }
        if (!before.isBefore(after)) {
            summaryLabel.setText("The before date must be earlier than the after date.");
            return;
        }
        if (after.isAfter(LocalDate.now())) {
            summaryLabel.setText("The after date cannot be in the future.");
            return;
        }

        final String communityId = (String) communityBox.getSelectedItem();
        final String hazard = (String) hazardBox.getSelectedItem();
        compareButton.setEnabled(false);
        summaryLabel.setText("Downloading satellite pictures...");
        new SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() {
                controller.execute(communityId, hazard, before, after);
                return null;
            }

            @Override
            protected void done() {
                compareButton.setEnabled(true);
            }
        }.execute();
    }

    private static JLabel pictureLabel(String text) {
        final JLabel label = new JLabel(text, SwingConstants.CENTER);
        label.setHorizontalTextPosition(SwingConstants.CENTER);
        label.setVerticalTextPosition(SwingConstants.BOTTOM);
        return label;
    }

    private static void showPicture(JLabel label, int[] pixels, CompareImageryState state, String caption,
                                    String fallback) {
        final int width = state.getImageWidth();
        final int height = state.getImageHeight();
        if (width <= 0 || height <= 0 || pixels.length != width * height) {
            label.setIcon(null);
            label.setText(fallback);
            return;
        }
        final BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        image.setRGB(0, 0, width, height, pixels, 0, width);
        markCommunity(image);
        final double scale = Math.min(1.0, (double) DISPLAY_SIZE / Math.max(width, height));
        final Image shown = image.getScaledInstance((int) (width * scale), (int) (height * scale),
                Image.SCALE_SMOOTH);
        label.setIcon(new ImageIcon(shown));
        label.setText(caption.isEmpty() ? fallback : caption);
    }

    /** The pictures are centred on the community, so a ring in the middle marks it. */
    private static void markCommunity(BufferedImage image) {
        final Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(MARKER_COLOUR);
        g.setStroke(new BasicStroke(MARKER_WIDTH));
        g.drawOval(image.getWidth() / 2 - MARKER_RADIUS, image.getHeight() / 2 - MARKER_RADIUS,
                MARKER_RADIUS * 2, MARKER_RADIUS * 2);
        g.dispose();
    }
}
