package view;

import java.awt.BorderLayout;
import java.beans.PropertyChangeEvent;
import java.beans.PropertyChangeListener;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.concurrent.ExecutionException;

import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.JTextField;
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;

import interface_adapter.ViewModel;
import interface_adapter.nearby_fires.NearbyFiresController;
import interface_adapter.nearby_fires.NearbyFiresState;

/**
 * Map of nearby fires with the wind direction and threat rating. Owner: Hamza.
 */
public class FireMapView extends JPanel implements PropertyChangeListener {

    private static final int DEFAULT_RADIUS_KM = 100;
    private static final int MAX_RADIUS_KM = 500;
    private static final int RADIUS_STEP_KM = 25;
    private static final int DEFAULT_DAYS = 3;
    private static final int MAX_DAYS = 5;
    private static final int DATE_COLUMNS = 8;

    private final ViewModel<NearbyFiresState> viewModel;
    private final JComboBox<String> communityBox = new JComboBox<>();
    private final JSpinner radiusSpinner = new JSpinner(
        new SpinnerNumberModel(DEFAULT_RADIUS_KM, RADIUS_STEP_KM, MAX_RADIUS_KM, RADIUS_STEP_KM));
    private final JSpinner daysSpinner = new JSpinner(new SpinnerNumberModel(DEFAULT_DAYS, 1, MAX_DAYS, 1));
    private final JTextField asOfField = new JTextField(DATE_COLUMNS);
    private final JButton checkButton = new JButton("Check for fires");
    private final MapPanel mapPanel = new MapPanel();
    private final JLabel summaryLabel = new JLabel(" ");
    private final DefaultListModel<String> reasonsModel = new DefaultListModel<>();
    private final JList<String> reasonsList = new JList<>(reasonsModel);
    private NearbyFiresController controller;

    /**
     * Creates the view.
     *
     * @param viewModel the wildfire view model
     */
    public FireMapView(ViewModel<NearbyFiresState> viewModel) {
        super(new BorderLayout());
        this.viewModel = viewModel;

        communityBox.setName("communityBox");
        radiusSpinner.setName("radiusSpinner");
        daysSpinner.setName("daysSpinner");
        asOfField.setName("asOfField");
        asOfField.setToolTipText("Last day to look at, as yyyy-mm-dd. Leave blank for today.");
        checkButton.setName("checkButton");
        summaryLabel.setName("summaryLabel");
        reasonsList.setName("reasonsList");

        final JPanel top = new JPanel();
        top.add(new JLabel("Community:"));
        top.add(communityBox);
        top.add(new JLabel("Radius km:"));
        top.add(radiusSpinner);
        top.add(new JLabel("Days:"));
        top.add(daysSpinner);
        top.add(new JLabel("As of (yyyy-mm-dd):"));
        top.add(asOfField);
        top.add(checkButton);

        final JPanel side = new JPanel(new BorderLayout());
        side.add(summaryLabel, BorderLayout.NORTH);
        side.add(new JScrollPane(reasonsList), BorderLayout.CENTER);

        add(top, BorderLayout.NORTH);
        add(mapPanel, BorderLayout.CENTER);
        add(side, BorderLayout.EAST);

        checkButton.addActionListener(event -> check());
        viewModel.addPropertyChangeListener(this);
    }

    public void setController(NearbyFiresController controller) {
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

    /** Reads the controls and runs the use case off the event thread so the window stays responsive. */
    private void check() {
        if (controller == null || communityBox.getSelectedItem() == null) {
            return;
        }
        final LocalDate asOf;
        try {
            asOf = asOfField.getText().isBlank() ? null : LocalDate.parse(asOfField.getText().trim());
        } catch (DateTimeParseException ex) {
            summaryLabel.setText("Type the date as yyyy-mm-dd, or leave it blank for today.");
            return;
        }
        if (asOf != null && asOf.isAfter(LocalDate.now())) {
            summaryLabel.setText("The date cannot be in the future.");
            return;
        }
        final String communityId = (String) communityBox.getSelectedItem();
        final double radiusKm = ((Number) radiusSpinner.getValue()).doubleValue();
        final int days = (Integer) daysSpinner.getValue();

        checkButton.setEnabled(false);
        summaryLabel.setText("Checking for fires...");
        new SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() {
                controller.execute(communityId, radiusKm, days, asOf);
                return null;
            }

            @Override
            protected void done() {
                checkButton.setEnabled(true);
                try {
                    get();
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException ex) {
                    summaryLabel.setText("Something went wrong: " + ex.getCause().getMessage());
                }
            }
        }.execute();
    }

    @Override
    public void propertyChange(PropertyChangeEvent event) {
        SwingUtilities.invokeLater(() -> {
            final NearbyFiresState state = viewModel.getState();
            final boolean failed = !state.getError().isEmpty();
            summaryLabel.setText(failed
                ? state.getError() : state.getSummary() + "  |  Threat: " + state.getLevel());
            reasonsModel.clear();
            if (failed) {
                mapPanel.setData(new double[0], List.of(), Double.NaN);
            } else {
                state.getReasons().forEach(reasonsModel::addElement);
                mapPanel.setData(state.getArea(), state.getFirePoints(), state.getWindFromDeg());
            }
            mapPanel.repaint();
        });
    }
}
