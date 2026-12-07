package view;

import java.awt.BorderLayout;
import java.beans.PropertyChangeEvent;
import java.beans.PropertyChangeListener;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Calendar;
import java.util.Date;
import java.util.List;

import java.util.concurrent.ExecutionException;
import javax.swing.SwingWorker;

import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.SpinnerDateModel;
import javax.swing.SwingUtilities;

import interface_adapter.ViewModel;
import interface_adapter.flood_risk.FloodRiskController;
import interface_adapter.flood_risk.FloodRiskState;

/**
 * Flood rating, reasons and flow chart. Owner: Lucas.
 */
public class FloodRiskView extends JPanel implements PropertyChangeListener {
    
    /** Shown while the data downloads. */
    public static final String WORKING = "Checking rivers and weather...";

    /** First day with river-flow data. */
    public static final LocalDate EARLIEST = LocalDate.of(1984, 1, 1);

    private final ViewModel<FloodRiskState> viewModel;
    private final JComboBox<String> communityBox = new JComboBox<>();
    private final JSpinner dateSpinner = new JSpinner(new SpinnerDateModel(toDate(LocalDate.now()),
            toDate(EARLIEST), toDate(LocalDate.now()), Calendar.DAY_OF_MONTH));
    private final JButton assessButton = new JButton("Assess flood risk");
    private final JLabel levelLabel = new JLabel(" ");
    private final DefaultListModel<String> reasonsModel = new DefaultListModel<>();
    private final JLabel messageLabel = new JLabel(" ");
    private FloodRiskController controller;

    /**
     * Creates the view.
     *
     * @param viewModel the flood risk view model
     */
    public FloodRiskView(ViewModel<FloodRiskState> viewModel) {
        super(new BorderLayout());
        this.viewModel = viewModel;
        communityBox.setName("communityBox");
        dateSpinner.setName("dateSpinner");
        dateSpinner.setEditor(new JSpinner.DateEditor(dateSpinner, "yyyy-MM-dd"));
        assessButton.setName("assessButton");
        levelLabel.setName("levelLabel");
        messageLabel.setName("messageLabel");

        final JPanel top = new JPanel();
        top.add(new JLabel("Community:"));
        top.add(communityBox);
        top.add(new JLabel("As of:"));
        top.add(dateSpinner);
        top.add(assessButton);

        final JPanel centre = new JPanel(new BorderLayout());
        centre.add(levelLabel, BorderLayout.NORTH);
        centre.add(new JScrollPane(new JList<>(reasonsModel)), BorderLayout.CENTER);
        // TODO Lucas: JFreeChart ChartPanel of forecast flow vs usual flow, BorderLayout.SOUTH

        add(top, BorderLayout.NORTH);
        add(centre, BorderLayout.CENTER);
        add(messageLabel, BorderLayout.SOUTH);

        assessButton.addActionListener(event -> assess());
        viewModel.addPropertyChangeListener(this);
    }

    public void setController(FloodRiskController controller) {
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
        SwingUtilities.invokeLater(() -> show(viewModel.getState()));
    }

    /** Asks for a rating in the background, so the window never freezes. */
    private void assess() {
        final String communityId = (String) communityBox.getSelectedItem();
        if (controller == null || communityId == null) {
            return;
        }
        final LocalDate asOf = ((Date) dateSpinner.getValue()).toInstant().atZone(ZoneId.systemDefault())
                .toLocalDate();
        assessButton.setEnabled(false);
        messageLabel.setText(WORKING);
        new SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() {
                controller.execute(communityId, asOf);
                return null;
            }

            @Override
            protected void done() {
                assessButton.setEnabled(true);
                try {
                    get();
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException ex) {
                    messageLabel.setText("Something went wrong: " + ex.getCause().getMessage());
                }
            }
        }.execute();
    }

    private void show(FloodRiskState state) {
        levelLabel.setText(state.getHeading().isEmpty() ? " "
                : state.getHeading() + ": " + state.getOverallLevel() + " flood risk");
        reasonsModel.clear();
        state.getReasons().forEach(reasonsModel::addElement);
        final String text = state.getError().isEmpty() ? state.getNote() : state.getError();
        messageLabel.setText(text.isEmpty() ? " " : text);
    }

    private static Date toDate(LocalDate day) {
        return Date.from(day.atStartOfDay(ZoneId.systemDefault()).toInstant());
    }
}
