package interface_adapter.nearby_fires;

import java.util.ArrayList;
import java.util.List;

/**
 * Everything the wildfire screen shows, already formatted. Owner: Hamza.
 */
public class NearbyFiresState {

    private String summary = "";
    private String level = "";
    private List<String> reasons = new ArrayList<>();
    private List<double[]> firePoints = new ArrayList<>();
    private double windFromDeg = Double.NaN;
    private double[] area = new double[0];
    private String error = "";

    public String getSummary() {
        return summary;
    }

    public void setSummary(String summary) {
        this.summary = summary;
    }

    public String getLevel() {
        return level;
    }

    public void setLevel(String level) {
        this.level = level;
    }

    public List<String> getReasons() {
        return reasons;
    }

    public void setReasons(List<String> reasons) {
        this.reasons = reasons;
    }

    /**
     * Fire positions to draw.
     *
     * @return {latitude, longitude} pairs
     */
    public List<double[]> getFirePoints() {
        return firePoints;
    }

    public void setFirePoints(List<double[]> firePoints) {
        this.firePoints = firePoints;
    }

    public double getWindFromDeg() {
        return windFromDeg;
    }

    public void setWindFromDeg(double windFromDeg) {
        this.windFromDeg = windFromDeg;
    }

    /**
     * The searched area, so the map can place the fire points.
     *
     * @return {minLat, minLon, maxLat, maxLon}, or an empty array before the first check
     */
    public double[] getArea() {
        return area.clone();
    }

    public void setArea(double[] area) {
        this.area = area.clone();
    }

    public String getError() {
        return error;
    }

    public void setError(String error) {
        this.error = error;
    }
}
