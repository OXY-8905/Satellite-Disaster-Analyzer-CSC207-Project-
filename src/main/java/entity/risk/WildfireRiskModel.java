package entity.risk;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import entity.Community;
import entity.FireDetection;
import entity.Hazard;
import entity.RiskAssessment;
import entity.RiskFactor;

/**
 * Wildfire rules (Strategy). Owner: Hamza.
 *
 * <p>Each rule adds points; the total (capped at 100) becomes the level:
 * 0-24 Low, 25-49 Moderate, 50-74 High, 75-100 Severe.</p>
 * <ul>
 *   <li>Distance to nearest fire: under 10 km +60, 10-25 km +40, 25-50 km +25, 50-100 km +10,
 *       100 km or more +0</li>
 *   <li>Wind blowing from the nearest fire toward the community (within 45 degrees) +20</li>
 *   <li>10 or more detections in the radius +10</li>
 *   <li>Any detection of 100 MW or more +10</li>
 * </ul>
 * No fires in the radius means no reasons, a score of 0 and a Low rating.
 */
public class WildfireRiskModel implements RiskModel<FireConditions> {

    /** Nearest fire closer than this (km) is the highest distance band. */
    public static final double VERY_CLOSE_KM = 10;
    /** Upper limit (km) of the "close" band. */
    public static final double CLOSE_KM = 25;
    /** Upper limit (km) of the "near" band. */
    public static final double NEAR_KM = 50;
    /** Upper limit (km) of the "within range" band. */
    public static final double IN_RANGE_KM = 100;

    /** Points for a fire closer than {@link #VERY_CLOSE_KM}. */
    public static final int VERY_CLOSE_POINTS = 60;
    /** Points for a fire closer than {@link #CLOSE_KM}. */
    public static final int CLOSE_POINTS = 40;
    /** Points for a fire closer than {@link #NEAR_KM}. */
    public static final int NEAR_POINTS = 25;
    /** Points for a fire closer than {@link #IN_RANGE_KM}. */
    public static final int IN_RANGE_POINTS = 10;

    /** How far (degrees) the wind may be off the fire's direction and still count as "toward us". */
    public static final double WIND_TOLERANCE_DEG = 45;
    /** Points when the wind blows from the fire toward the community. */
    public static final int WIND_POINTS = 20;

    /** Number of detections that counts as "many fires". */
    public static final int MANY_FIRES = 10;
    /** Points for many detections. */
    public static final int MANY_FIRES_POINTS = 10;

    /** Intensity (megawatts) that counts as a strong fire. */
    public static final double STRONG_FIRE_MW = 100;
    /** Points for a strong fire. */
    public static final int STRONG_FIRE_POINTS = 10;

    private static final double HALF_TURN_DEG = 180;
    private static final double FULL_TURN_DEG = 360;

    @Override
    public RiskAssessment assess(Community community, FireConditions conditions, LocalDate day) {
        final List<RiskFactor> factors = new ArrayList<>();
        final List<FireDetection> fires = conditions.fires();
        if (!fires.isEmpty()) {
            final FireDetection nearest = fires.stream()
                .min(Comparator.comparingDouble(fire -> fire.distanceKmTo(community)))
                .orElseThrow();
            factors.add(distanceFactor(nearest.distanceKmTo(community)));
            addWindFactor(factors, community, nearest, conditions.windFromDeg());
            addCountFactor(factors, fires.size());
            addIntensityFactor(factors, fires);
        }
        return new RiskAssessment(community, Hazard.WILDFIRE, day, factors);
    }

    private static RiskFactor distanceFactor(double km) {
        final String text = "Nearest fire is " + Math.round(km) + " km away";
        final int points;
        if (km < VERY_CLOSE_KM) {
            points = VERY_CLOSE_POINTS;
        } else if (km < CLOSE_KM) {
            points = CLOSE_POINTS;
        } else if (km < NEAR_KM) {
            points = NEAR_POINTS;
        } else if (km < IN_RANGE_KM) {
            points = IN_RANGE_POINTS;
        } else {
            points = 0;
        }
        return new RiskFactor(text, points);
    }

    private static void addWindFactor(List<RiskFactor> factors, Community community,
                                      FireDetection nearest, double windFromDeg) {
        if (Double.isNaN(windFromDeg)) {
            return;
        }
        // Wind FROM the fire's direction carries the fire toward the community.
        final double fireBearing = community.bearingTo(nearest.latitude(), nearest.longitude());
        if (angleBetween(windFromDeg, fireBearing) <= WIND_TOLERANCE_DEG) {
            factors.add(new RiskFactor("Wind is blowing from the fire toward the community", WIND_POINTS));
        }
    }

    private static void addCountFactor(List<RiskFactor> factors, int count) {
        if (count >= MANY_FIRES) {
            factors.add(new RiskFactor(count + " fire detections within the search radius", MANY_FIRES_POINTS));
        }
    }

    private static void addIntensityFactor(List<RiskFactor> factors, List<FireDetection> fires) {
        final double strongest = fires.stream().mapToDouble(FireDetection::radiativePowerMw).max().orElse(0);
        if (strongest >= STRONG_FIRE_MW) {
            factors.add(new RiskFactor("Strongest fire gives off " + Math.round(strongest) + " MW",
                STRONG_FIRE_POINTS));
        }
    }

    /** Smallest angle between two compass directions, 0 to 180 degrees. */
    private static double angleBetween(double first, double second) {
        final double diff = Math.abs(first - second) % FULL_TURN_DEG;
        return diff > HALF_TURN_DEG ? FULL_TURN_DEG - diff : diff;
    }
}
