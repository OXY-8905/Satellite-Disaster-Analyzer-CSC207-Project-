package use_case.flood_risk;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import entity.Community;
import entity.FlowForecast;
import entity.GaugeReading;
import entity.RiskAssessment;
import entity.RiverGauge;
import entity.WeatherOutlook;
import entity.risk.FloodConditions;
import entity.risk.RiskModel;
import use_case.shared.CommunityProvider;
import use_case.shared.DataUnavailableException;

/**
 * Rates flood risk for the next 7 days. Owner: Lucas.
 *
 * <p>Gathers the river-flow forecast and history, the weather and, if a gauge is close enough,
 * its recent readings, then asks the {@link RiskModel} (Strategy) to rate each day. Without gauge
 * readings it still rates from the forecasts and says so. If river flow or weather is missing it
 * reports "Cannot assess" instead of a misleading Low.</p>
 */
public class FloodRiskInteractor implements FloodRiskInputBoundary {

    /** Number of days rated. */
    public static final int DAYS = 7;
    /** How far to look for a river gauge. */
    public static final double GAUGE_RADIUS_KM = 50;
    /** The start of every message about missing data. */
    public static final String CANNOT_ASSESS = "Cannot assess flood risk: ";

    private final CommunityProvider communities;
    private final RiverDataAccessInterface riverData;
    private final FloodWeatherDataAccessInterface weatherData;
    private final RiskModel<FloodConditions> model;
    private final FloodRiskOutputBoundary presenter;
    private final Clock clock;

    /**
     * Creates the interactor using the computer's clock for "today".
     *
     * @param communities where communities come from
     * @param riverData   river flow and gauges
     * @param weatherData rain, snow and temperature
     * @param model       the flood rules
     * @param presenter   receives the result
     */
    public FloodRiskInteractor(CommunityProvider communities, RiverDataAccessInterface riverData,
                               FloodWeatherDataAccessInterface weatherData, RiskModel<FloodConditions> model,
                               FloodRiskOutputBoundary presenter) {
        this(communities, riverData, weatherData, model, presenter, Clock.systemDefaultZone());
    }

    /**
     * Creates the interactor with a chosen clock, so tests can fix what "today" is.
     *
     * @param communities where communities come from
     * @param riverData   river flow and gauges
     * @param weatherData rain, snow and temperature
     * @param model       the flood rules
     * @param presenter   receives the result
     * @param clock       gives today's date when the input has no as-of date
     */
    public FloodRiskInteractor(CommunityProvider communities, RiverDataAccessInterface riverData,
                               FloodWeatherDataAccessInterface weatherData, RiskModel<FloodConditions> model,
                               FloodRiskOutputBoundary presenter, Clock clock) {
        this.communities = communities;
        this.riverData = riverData;
        this.weatherData = weatherData;
        this.model = model;
        this.presenter = presenter;
        this.clock = clock;
    }

    @Override
    public void execute(FloodRiskInputData input) {
        final Optional<Community> found = communities.findById(input.communityId());
        if (found.isEmpty()) {
            presenter.prepareFailView("Unknown community: " + input.communityId());
            return;
        }
        final Community community = found.get();
        final LocalDate from = input.asOf() != null ? input.asOf() : LocalDate.now(clock);

        // Small rivers: ask for the flow where the gauge is, since it sits on the river
        final Optional<RiverGauge> gauge = nearestGauge(community);
        final double latitude = gauge.map(RiverGauge::latitude).orElse(community.latitude());
        final double longitude = gauge.map(RiverGauge::longitude).orElse(community.longitude());
        final List<GaugeReading> readings = gauge.map(nearest -> readingsUpTo(nearest, from)).orElse(List.of());

        final FloodConditions conditions;
        try {
            conditions = new FloodConditions(riverData.getFlowForecast(latitude, longitude, from, DAYS),
                    riverData.getFlowHistory(latitude, longitude), weatherData.getWeather(community, from, DAYS),
                    readings);
        } catch (DataUnavailableException ex) {
            presenter.prepareFailView(CANNOT_ASSESS + ex.getMessage());
            return;
        }
        final Optional<String> missing = missingData(conditions, from);
        if (missing.isPresent()) {
            presenter.prepareFailView(CANNOT_ASSESS + missing.get());
            return;
        }
        presenter.prepareSuccessView(rate(community, conditions, from));
    }

    private Optional<RiverGauge> nearestGauge(Community community) {
        try {
            return riverData.findNearestGauge(community, GAUGE_RADIUS_KM);
        } catch (DataUnavailableException ex) {
            return Optional.empty();
        }
    }

    private List<GaugeReading> readingsUpTo(RiverGauge gauge, LocalDate upTo) {
        try {
            return riverData.getRecentReadings(gauge, upTo);
        } catch (DataUnavailableException ex) {
            return List.of();
        }
    }

    private static Optional<String> missingData(FloodConditions conditions, LocalDate from) {
        final LocalDate last = from.plusDays(DAYS - 1);
        if (!hasFlowBetween(conditions.forecast(), from, last)) {
            return Optional.of("no river-flow forecast for " + from + " to " + last);
        }
        if (Double.isNaN(conditions.history().median(from.getDayOfYear()))) {
            return Optional.of("no past river flows to compare with");
        }
        final WeatherOutlook weather = conditions.weather();
        if (from.isBefore(weather.firstDay()) || from.isAfter(weather.lastDay())) {
            return Optional.of("no weather for " + from);
        }
        return Optional.empty();
    }

    private static boolean hasFlowBetween(FlowForecast forecast, LocalDate from, LocalDate last) {
        for (LocalDate day = from; !day.isAfter(last); day = day.plusDays(1)) {
            if (!Double.isNaN(forecast.flowOn(day))) {
                return true;
            }
        }
        return false;
    }

    private FloodRiskOutputData rate(Community community, FloodConditions conditions, LocalDate from) {
        final List<RiskAssessment> ratings = new ArrayList<>();
        final List<Double> forecastFlow = new ArrayList<>();
        final List<Double> usualFlow = new ArrayList<>();
        for (int i = 0; i < DAYS; i++) {
            final LocalDate day = from.plusDays(i);
            ratings.add(model.assess(community, conditions, day));
            forecastFlow.add(conditions.forecast().flowOn(day));
            usualFlow.add(conditions.history().median(day.getDayOfYear()));
        }
        return new FloodRiskOutputData(community.name(), List.copyOf(ratings), List.copyOf(forecastFlow),
                List.copyOf(usualFlow), !conditions.gaugeReadings().isEmpty());
    }
}
