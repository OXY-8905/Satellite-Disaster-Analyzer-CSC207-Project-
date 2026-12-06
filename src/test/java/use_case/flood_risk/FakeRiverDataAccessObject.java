package use_case.flood_risk;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import entity.Community;
import entity.FlowForecast;
import entity.FlowHistory;
import entity.GaugeReading;
import entity.RiverGauge;
import use_case.shared.DataUnavailableException;

/**
 * River data for tests: hand-made forecasts, history, gauge and readings, and a switch to
 * pretend a service is down. It also remembers where and from when flow was asked for.
 * Owner: Lucas.
 */
public class FakeRiverDataAccessObject implements RiverDataAccessInterface {

    private FlowForecast forecast;
    private FlowHistory history;
    private RiverGauge gauge;
    private List<GaugeReading> readings = List.of();
    private boolean flowDown;
    private boolean readingsDown;
    private double askedLatitude = Double.NaN;
    private double askedLongitude = Double.NaN;
    private LocalDate askedFrom;

    /** Sets the forecast and history to return. */
    public FakeRiverDataAccessObject withFlow(FlowForecast newForecast, FlowHistory newHistory) {
        forecast = newForecast;
        history = newHistory;
        return this;
    }

    /** Sets the nearest gauge and its readings. */
    public FakeRiverDataAccessObject withGauge(RiverGauge newGauge, List<GaugeReading> newReadings) {
        gauge = newGauge;
        readings = List.copyOf(newReadings);
        return this;
    }

    /** Makes the forecast and history calls fail. */
    public FakeRiverDataAccessObject flowServiceDown() {
        flowDown = true;
        return this;
    }

    /** Makes the gauge readings call fail. */
    public FakeRiverDataAccessObject readingsServiceDown() {
        readingsDown = true;
        return this;
    }

    /** @return the latitude the forecast was asked for, or NaN if never asked */
    public double getAskedLatitude() {
        return askedLatitude;
    }

    /** @return the longitude the forecast was asked for, or NaN if never asked */
    public double getAskedLongitude() {
        return askedLongitude;
    }

    /** @return the first day the forecast was asked for, or null if never asked */
    public LocalDate getAskedFrom() {
        return askedFrom;
    }

    @Override
    public FlowForecast getFlowForecast(double latitude, double longitude, LocalDate from, int days) {
        if (flowDown) {
            throw new DataUnavailableException("the river-flow service is down");
        }
        askedLatitude = latitude;
        askedLongitude = longitude;
        askedFrom = from;
        return forecast;
    }

    @Override
    public FlowHistory getFlowHistory(double latitude, double longitude) {
        if (flowDown) {
            throw new DataUnavailableException("the river-flow service is down");
        }
        return history;
    }

    @Override
    public Optional<RiverGauge> findNearestGauge(Community community, double maxKm) {
        return Optional.ofNullable(gauge);
    }

    @Override
    public List<GaugeReading> getRecentReadings(RiverGauge riverGauge, LocalDate upTo) {
        if (readingsDown) {
            throw new DataUnavailableException("the gauge service is down");
        }
        return readings;
    }
}
