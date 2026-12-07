// FILE: src/test/java/interface_adapter/nearby_fires/NearbyFiresPresenterTest.java  (new file)
package interface_adapter.nearby_fires;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;

import entity.BoundingBox;
import entity.Community;
import entity.FireDetection;
import entity.RiskAssessment;
import entity.risk.FireConditions;
import entity.risk.WildfireRiskModel;
import interface_adapter.ViewModel;
import use_case.nearby_fires.NearbyFiresOutputData;

/**
 * Unit tests for how fires and ratings are turned into screen text. Owner: Hamza.
 */
class NearbyFiresPresenterTest {

  private static final Community TOWN = new Community("test-mb", "Testville", "MB", 51.0, -97.0);
  private static final LocalDate DAY = LocalDate.of(2024, 7, 22);

  private final ViewModel<NearbyFiresState> viewModel = new ViewModel<>("nearby fires");
  private final NearbyFiresPresenter presenter;
  private int changes;

  NearbyFiresPresenterTest() {
    viewModel.setState(new NearbyFiresState());
    viewModel.addPropertyChangeListener(event -> changes++);
    presenter = new NearbyFiresPresenter(viewModel);
  }

  private static FireDetection fireAt(double lat, double lon, double megawatts) {
    return new FireDetection(lat, lon, LocalDateTime.of(2024, 7, 22, 12, 0), "high", megawatts);
  }

  private static NearbyFiresOutputData output(List<FireDetection> fires, double nearestKm, double bearing,
                                              double wind) {
    final RiskAssessment assessment = new WildfireRiskModel()
        .assess(TOWN, new FireConditions(fires, wind, 100), DAY);
    return new NearbyFiresOutputData("Testville", TOWN.areaAround(100), fires, nearestKm, bearing, wind,
        assessment);
  }

  @Test
  void summaryNamesTheCountDistanceAndDirectionOfTheNearestFire() {
    final List<FireDetection> fires = List.of(fireAt(51.1, -97.1, 1), fireAt(51.2, -97.3, 1),
        fireAt(51.3, -97.0, 1));
    presenter.prepareSuccessView(output(fires, 18.4, 315, 90));

    assertEquals("3 fires, nearest 18 km NW", viewModel.getState().getSummary());
  }

  @Test
  void oneFireIsSingular() {
    presenter.prepareSuccessView(output(List.of(fireAt(51.1, -97.0, 1)), 12, 0, 90));

    assertEquals("1 fire, nearest 12 km N", viewModel.getState().getSummary());
  }

  @Test
  void noFiresSaysSoAndRatesLow() {
    presenter.prepareSuccessView(output(List.of(), Double.NaN, Double.NaN, 90));
    final NearbyFiresState state = viewModel.getState();

    assertEquals("No fires found", state.getSummary());
    assertEquals("Low", state.getLevel());
    assertEquals(List.of("No fire detections near the community"), state.getReasons());
    assertTrue(state.getFirePoints().isEmpty());
  }

  @Test
  void levelIsWrittenInWords() {
    presenter.prepareSuccessView(output(List.of(fireAt(51.05, -97.0, 1)), 5.6, 0, 0));

    assertEquals("Severe", viewModel.getState().getLevel());
  }

  @Test
  void reasonsShowTheirPoints() {
    presenter.prepareSuccessView(output(List.of(fireAt(51.05, -97.0, 1)), 5.6, 0, 0));

    assertEquals(List.of("Nearest fire is 6 km away (+60 points)",
            "Wind is blowing from the fire toward the community (+20 points)"),
        viewModel.getState().getReasons());
  }

  @Test
  void zeroPointReasonsHaveNoPointsText() {
    presenter.prepareSuccessView(output(List.of(fireAt(52.5, -97.0, 1)), 166.8, 0, 90));

    assertEquals(List.of("Nearest fire is 167 km away"), viewModel.getState().getReasons());
  }

  @Test
  void unknownWindIsExplained() {
    presenter.prepareSuccessView(output(List.of(fireAt(51.05, -97.0, 1)), 5.6, 0, Double.NaN));

    assertTrue(viewModel.getState().getReasons().contains("Wind direction is unavailable, so wind was not rated"));
    assertTrue(Double.isNaN(viewModel.getState().getWindFromDeg()));
  }

  @Test
  void mapDataIsPassedOn() {
    presenter.prepareSuccessView(output(List.of(fireAt(51.1, -97.1, 1)), 15, 330, 200));
    final NearbyFiresState state = viewModel.getState();
    final BoundingBox box = TOWN.areaAround(100);

    assertEquals(1, state.getFirePoints().size());
    assertEquals(51.1, state.getFirePoints().get(0)[0], 1e-9);
    assertEquals(-97.1, state.getFirePoints().get(0)[1], 1e-9);
    assertEquals(200, state.getWindFromDeg(), 1e-9);
    assertEquals(box.minLat(), state.getArea()[0], 1e-9);
    assertEquals(box.maxLon(), state.getArea()[3], 1e-9);
  }

  @Test
  void successClearsAnEarlierErrorAndNotifiesTheView() {
    presenter.prepareFailView("boom");
    presenter.prepareSuccessView(output(List.of(), Double.NaN, Double.NaN, 90));

    assertEquals("", viewModel.getState().getError());
    assertEquals(2, changes);
  }

  @Test
  void failShowsTheErrorAndNotifiesTheView() {
    presenter.prepareFailView("Fire data is unavailable: offline");

    assertEquals("Fire data is unavailable: offline", viewModel.getState().getError());
    assertEquals(1, changes);
  }

  @Test
  void compassPointsCoverTheCircle() {
    assertEquals("N", NearbyFiresPresenter.compass(0));
    assertEquals("N", NearbyFiresPresenter.compass(359));
    assertEquals("NE", NearbyFiresPresenter.compass(45));
    assertEquals("E", NearbyFiresPresenter.compass(90));
    assertEquals("SE", NearbyFiresPresenter.compass(135));
    assertEquals("S", NearbyFiresPresenter.compass(180));
    assertEquals("SW", NearbyFiresPresenter.compass(225));
    assertEquals("W", NearbyFiresPresenter.compass(270));
    assertEquals("NW", NearbyFiresPresenter.compass(315));
  }
}
