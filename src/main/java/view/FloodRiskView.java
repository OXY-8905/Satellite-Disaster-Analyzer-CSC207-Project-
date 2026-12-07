package view;

import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.beans.PropertyChangeEvent;
import java.beans.PropertyChangeListener;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.concurrent.ExecutionException;

import javax.swing.BorderFactory;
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
import javax.swing.SwingWorker;

import org.jfree.chart.ChartFactory;
import org.jfree.chart.ChartPanel;
import org.jfree.chart.JFreeChart;
import org.jfree.chart.plot.CategoryPlot;
import org.jfree.data.category.DefaultCategoryDataset;

import interface_adapter.ViewModel;
import interface_adapter.flood_risk.FloodRiskController;
import interface_adapter.flood_risk.FloodRiskState;

/**
 * Flood rating, reasons and flow chart. Owner: Lucas.
 *
 * <p>The rating needs river and weather data from the internet, so it is fetched in a
 * {@link SwingWorker}: the window keeps responding, and the button is off until it is done.</p>
 */
public class FloodRiskView extends JPanel implements PropertyChangeListener {

    /** First day with river-flow data. */
    public static final LocalDate EARLIEST = LocalDate.of(1984, 1, 1);
    /** Shown while the data downloads. */
    public static final String WORKING = "Checking rivers and weather...";
    /** Chart line for the forecast. */
    public static final String FORECAST_LINE = "Forecast flow";
    /** Chart line for the median of past years. */
    public static final String USUAL_LINE = "Usual flow for the time of year";

    private static final float HEADING_SIZE = 18f;
    private static final BasicStroke LINE = new BasicStroke(2f);
    private static final int REASONS_HEIGHT = 140;

    private final ViewModel<FloodRiskState> viewModel;
    private final JComboBox<String> communityBox = new JComboBox<>();
    private final JSpinner dateSpinner = new JSpinner(new SpinnerDateModel(toDate(LocalDate.now()),
            toDate(EARLIEST), toDate(LocalDate.now()), Calendar.DAY_OF_MONTH));
    private final JButton assessButton = new JButton("Assess flood risk");
    private final JLabel levelLabel = new JLabel(" ");
    private final DefaultCategoryDataset flows = new DefaultCategoryDataset();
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
        levelLabel.setFont(levelLabel.getFont().deriveFont(Font.BOLD, HEADING_SIZE));
        messageLabel.setName("messageLabel");

        final JPanel top = new JPanel();
        top.add(new JLabel("Community:"));
        top.add(communityBox);
        top.add(new JLabel("As of:"));
        top.add(dateSpinner);
        top.add(assessButton);

        final JFreeChart chart = ChartFactory.createLineChart(null, null, "River flow (m3/s)", flows);
        final CategoryPlot plot = chart.getCategoryPlot();
        plot.setBackgroundPaint(Color.WHITE);
        plot.setRangeGridlinePaint(Color.LIGHT_GRAY);
        plot.getRenderer().setSeriesStroke(0, LINE);
        plot.getRenderer().setSeriesStroke(1, LINE);
        plot.getDomainAxis().setMaximumCategoryLabelLines(2);
        final ChartPanel chartPanel = new ChartPanel(chart);
        chartPanel.setName("flowChart");
        final JList<String> reasonsList = new JList<>(reasonsModel);
        reasonsList.setName("reasonsList");
        final JScrollPane reasons = new JScrollPane(reasonsList);
        reasons.setBorder(BorderFactory.createTitledBorder("Why"));
        reasons.setPreferredSize(new Dimension(0, REASONS_HEIGHT));

        final JPanel centre = new JPanel(new BorderLayout());
        centre.add(levelLabel, BorderLayout.NORTH);
        centre.add(chartPanel, BorderLayout.CENTER);
        centre.add(reasons, BorderLayout.SOUTH);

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
        flows.clear();
        for (int i = 0; i < state.getDailyLevels().size(); i++) {
            final String day = state.getDailyLevels().get(i);
            flows.addValue(chartValue(state.getForecastFlow(), i), FORECAST_LINE, day);
            flows.addValue(chartValue(state.getUsualFlow(), i), USUAL_LINE, day);
        }
        reasonsModel.clear();
        state.getReasons().forEach(reasonsModel::addElement);
        final String text = state.getError().isEmpty() ? state.getNote() : state.getError();
        messageLabel.setText(text.isEmpty() ? " " : text);
    }

    /** A day's flow, or null (a gap in the line) if there is none. */
    private static Double chartValue(List<Double> values, int day) {
        if (day >= values.size() || Double.isNaN(values.get(day))) {
            return null;
        }
        return values.get(day);
    }

    private static Date toDate(LocalDate day) {
        return Date.from(day.atStartOfDay(ZoneId.systemDefault()).toInstant());
    }
}
