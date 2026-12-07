package entity.risk;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import entity.Community;
import entity.FireDetection;
import entity.Hazard;
import entity.RiskAssessment;
import entity.RiskLevel;

/**
 * One test per wildfire rule. Owner: Hamza.
 */
class WildfireRiskModelTest {

  private static final double KM_PER_DEGREE = 111.195;
  private static final double RADIUS = 100;
  private static final LocalDate DAY = LocalDate.of(2024, 7, 22);
  private static final Community TOWN = new Community("test-mb", "Testville", "MB", 51.0, -97.0);

  private final WildfireRiskModel model = new WildfireRiskModel();

  /** A fire the given distance and compass bearing from the town. */
  private static FireDetection fire(double km, double bearingDeg, double megawatts) {
    final double rad = Math.toRadians(bearingDeg);
    final double lat = TOWN.latitude() + km * Math.cos(rad) / KM_PER_DEGREE;
    final double lon = TOWN.longitude()
        + km * Math.sin(rad) / (KM_PER_DEGREE * Math.cos(Math.toRadians(TOWN.latitude())));
    return new FireDetection(lat, lon, LocalDateTime.of(2024, 7, 22, 12, 0), "high", megawatts);
  }

  private RiskAssessment rate(double windFromDeg, FireDetection... fires) {
    return model.assess(TOWN, new FireConditions(List.of(fires), windFromDeg, RADIUS), DAY);
  }

  @Test
  void noFiresIsLowWithNoReasons() {
    final RiskAssessment result = rate(Double.NaN);
    assertEquals(0, result.getScore());
    assertEquals(RiskLevel.LOW, result.getLevel());
    assertTrue(result.getFactors().isEmpty());
    assertEquals(Hazard.WILDFIRE, result.getHazard());
    assertEquals(DAY, result.getAsOf());
  }

  @Test
  void fireUnderTenKmAdds60() {
    assertEquals(60, rate(Double.NaN, fire(5, 90, 1)).getScore());
  }

  @Test
  void fireTenToTwentyFiveKmAdds40() {
    assertEquals(40, rate(Double.NaN, fire(15, 90, 1)).getScore());
  }

  @Test
  void fireTwentyFiveToFiftyKmAdds25() {
    assertEquals(25, rate(Double.NaN, fire(40, 90, 1)).getScore());
  }

  @Test
  void fireFiftyToHundredKmAdds10() {
    assertEquals(10, rate(Double.NaN, fire(80, 90, 1)).getScore());
  }

  @Test
  void fireBeyondHundredKmAddsNothingButIsStillExplained() {
    final RiskAssessment result = rate(Double.NaN, fire(150, 90, 1));
    assertEquals(0, result.getScore());
    assertEquals(1, result.getFactors().size());
  }

  @Test
  void onlyTheNearestFireSetsTheDistancePoints() {
    assertEquals(40, rate(Double.NaN, fire(80, 90, 1), fire(15, 270, 1)).getScore());
  }

  @Test
  void windBlowingFromTheFireTowardTheTownAdds20() {
    // Fire due north (bearing 0); wind FROM the north blows toward the town.
    assertEquals(60 + 20, rate(0, fire(5, 0, 1)).getScore());
  }

  @Test
  void windBlowingAwayFromTheTownAddsNothing() {
    assertEquals(60, rate(180, fire(5, 0, 1)).getScore());
  }

  @Test
  void windWithinFortyFiveDegreesCountsAndBeyondDoesNot() {
    assertEquals(80, rate(45, fire(5, 0, 1)).getScore());
    assertEquals(60, rate(46, fire(5, 0, 1)).getScore());
  }

  @Test
  void windAngleWrapsAroundNorth() {
    // Wind from 350 and a fire at bearing 10 are only 20 degrees apart.
    assertEquals(80, rate(350, fire(5, 10, 1)).getScore());
  }

  @Test
  void unknownWindIsIgnored() {
    assertEquals(60, rate(Double.NaN, fire(5, 0, 1)).getScore());
  }

  @Test
  void tenDetectionsAdd10ButNineDoNot() {
    assertEquals(60 + 10, rate(Double.NaN, fires(10, 5)).getScore());
    assertEquals(60, rate(Double.NaN, fires(9, 5)).getScore());
  }

  @Test
  void aFireOfOneHundredMegawattsAdds10() {
    assertEquals(60 + 10, rate(Double.NaN, fire(5, 90, 100)).getScore());
    assertEquals(60, rate(Double.NaN, fire(5, 90, 99.9)).getScore());
  }

  @Test
  void closeFireWithWindTowardTownIsSevere() {
    assertEquals(RiskLevel.SEVERE, rate(0, fire(5, 0, 1)).getLevel());
  }

  @Test
  void eachLevelIsReachable() {
    assertEquals(RiskLevel.LOW, rate(Double.NaN, fire(80, 90, 1)).getLevel());
    assertEquals(RiskLevel.MODERATE, rate(Double.NaN, fire(40, 90, 1)).getLevel());
    assertEquals(RiskLevel.HIGH, rate(Double.NaN, fire(5, 90, 1)).getLevel());
    assertEquals(RiskLevel.SEVERE, rate(0, fire(5, 0, 1)).getLevel());
  }

  @Test
  void everyRuleTogetherGivesTheMaximumOf100() {
    final RiskAssessment result = rate(0, fires(10, 5, 0, 150));
    assertEquals(100, result.getScore());
    assertEquals(4, result.getFactors().size());
  }

  private static FireDetection[] fires(int count, double km) {
    return fires(count, km, 90, 1);
  }

  private static FireDetection[] fires(int count, double km, double bearingDeg, double megawatts) {
    final List<FireDetection> list = new ArrayList<>();
    for (int i = 0; i < count; i++) {
      list.add(fire(km, bearingDeg, megawatts));
    }
    return list.toArray(new FireDetection[0]);
  }
}
