package use_case.nearby_fires;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;

import data_access.DemoCommunityProvider;
import entity.BoundingBox;
import entity.Community;
import entity.FireDetection;
import entity.RiskLevel;
import entity.risk.WildfireRiskModel;
import use_case.shared.DataUnavailableException;

/**
 * Tests for story 3. Owner: Hamza.
 *
 * <p>Uses fakes for the fire and wind data, the demo communities and a recording presenter,
 * so no network, files or GUI are involved.</p>
 */
class NearbyFiresInteractorTest {

    private static final double KM_PER_DEGREE = 111.195;
    private static final String PEGUIS = "peguis-fn-mb";
    private static final LocalDate DAY = LocalDate.of(2024, 7, 22);
    private static final Community TOWN = new DemoCommunityProvider().findById(PEGUIS).orElseThrow();

    private final FakeFires fires = new FakeFires();
    private final FakeWind wind = new FakeWind();
    private final RecordingPresenter presenter = new RecordingPresenter();
    private final NearbyFiresInteractor interactor = new NearbyFiresInteractor(
        new DemoCommunityProvider(), fires, wind, new WildfireRiskModel(), presenter);

    /** A fire the given distance and compass bearing from Peguis. */
    private static FireDetection fire(double km, double bearingDeg, double megawatts) {
        final double rad = Math.toRadians(bearingDeg);
        final double lat = TOWN.latitude() + km * Math.cos(rad) / KM_PER_DEGREE;
        final double lon = TOWN.longitude()
            + km * Math.sin(rad) / (KM_PER_DEGREE * Math.cos(Math.toRadians(TOWN.latitude())));
        return new FireDetection(lat, lon, LocalDateTime.of(2024, 7, 22, 12, 0), "high", megawatts);
    }

    private void run(double radiusKm, int days, LocalDate asOf) {
        interactor.execute(new NearbyFiresInputData(PEGUIS, radiusKm, days, asOf));
    }

    @Test
    void noFiresRatesLow() {
        wind.fromDeg = 90;
        run(100, 3, DAY);

        assertNull(presenter.error);
        assertNotNull(presenter.output);
        assertTrue(presenter.output.fires().isEmpty());
        assertTrue(Double.isNaN(presenter.output.nearestKm()));
        assertTrue(Double.isNaN(presenter.output.nearestBearingDeg()));
        assertEquals(RiskLevel.LOW, presenter.output.assessment().getLevel());
        assertEquals("Peguis First Nation", presenter.output.communityName());
    }

    @Test
    void closeFireWithWindTowardTownRatesSevere() {
        fires.result = List.of(fire(5, 0, 1));
        wind.fromDeg = 0;
        run(100, 3, DAY);

        assertEquals(RiskLevel.SEVERE, presenter.output.assessment().getLevel());
        assertEquals(1, presenter.output.fires().size());
        assertEquals(0, presenter.output.windFromDeg(), 0.001);
    }

    @Test
    void firesOutsideRadiusAreIgnored() {
        // Radius 50 km. One fire is 30 km north (inside). Another is in the corner of the search box:
        // 45 km north and 45 km east, which is about 64 km away and so outside the circle.
        final FireDetection corner = new FireDetection(
            TOWN.latitude() + 45 / KM_PER_DEGREE,
            TOWN.longitude() + 45 / (KM_PER_DEGREE * Math.cos(Math.toRadians(TOWN.latitude()))),
            LocalDateTime.of(2024, 7, 22, 12, 0), "high", 1);
        fires.result = List.of(fire(30, 0, 1), corner, fire(200, 90, 1));
        run(50, 3, DAY);

        assertEquals(1, presenter.output.fires().size());
        assertEquals(30, presenter.output.nearestKm(), 0.5);
    }

    @Test
    void reportsTheNearestFiresDistanceAndDirection() {
        fires.result = List.of(fire(60, 180, 1), fire(20, 90, 1), fire(40, 270, 1));
        run(100, 3, DAY);

        assertEquals(3, presenter.output.fires().size());
        assertEquals(20, presenter.output.nearestKm(), 0.5);
        assertEquals(90, presenter.output.nearestBearingDeg(), 1.0);
    }

    @Test
    void asksForTheCommunitysAreaAndThePeriod() {
        run(100, 4, DAY);

        assertEquals(DAY, fires.lastDay);
        assertEquals(4, fires.days);
        assertEquals(TOWN.areaAround(100), fires.area);
        assertEquals(TOWN.areaAround(100), presenter.output.area());
    }

    @Test
    void noDateMeansToday() {
        run(100, 3, null);

        assertEquals(LocalDate.now(), fires.lastDay);
        assertEquals(LocalDate.now(), presenter.output.assessment().getAsOf());
    }

    @Test
    void unknownCommunityIsAnError() {
        interactor.execute(new NearbyFiresInputData("nowhere", 100, 3, DAY));

        assertEquals("Unknown community: nowhere", presenter.error);
        assertNull(presenter.output);
    }

    @Test
    void fireDataUnavailableShowsAnErrorInsteadOfARating() {
        fires.failure = new DataUnavailableException("cannot reach NASA FIRMS");
        run(100, 3, DAY);

        assertNull(presenter.output);
        assertEquals("Fire data is unavailable: cannot reach NASA FIRMS", presenter.error);
    }

    @Test
    void windUnavailableStillShowsFiresAndRatesWithoutTheWindRule() {
        fires.result = List.of(fire(5, 0, 1));
        wind.failure = new DataUnavailableException("no wind");
        run(100, 3, DAY);

        assertNull(presenter.error);
        assertTrue(Double.isNaN(presenter.output.windFromDeg()));
        assertEquals(60, presenter.output.assessment().getScore());
    }

    @Test
    void daysOutsideOneToFiveAreRejected() {
        run(100, 0, DAY);
        assertEquals("Choose between 1 and 5 days.", presenter.error);
        run(100, 6, DAY);
        assertEquals("Choose between 1 and 5 days.", presenter.error);
        assertNull(fires.lastDay);
    }

    @Test
    void radiusMustBePositive() {
        run(0, 3, DAY);

        assertEquals("The search radius must be more than 0 km.", presenter.error);
        assertNull(fires.lastDay);
    }

    // ---------------- fakes ----------------

    private static final class FakeFires implements FireDataAccessInterface {
        private List<FireDetection> result = List.of();
        private DataUnavailableException failure;
        private BoundingBox area;
        private LocalDate lastDay;
        private int days;

        @Override
        public List<FireDetection> findFires(BoundingBox searched, LocalDate last, int period) {
            if (failure != null) {
                throw failure;
            }
            this.area = searched;
            this.lastDay = last;
            this.days = period;
            return result;
        }
    }

    private static final class FakeWind implements WindDataAccessInterface {
        private double fromDeg = 90;
        private DataUnavailableException failure;

        @Override
        public double getWindFromDegrees(Community community, LocalDate day) {
            if (failure != null) {
                throw failure;
            }
            return fromDeg;
        }
    }

    private static final class RecordingPresenter implements NearbyFiresOutputBoundary {
        private NearbyFiresOutputData output;
        private String error;

        @Override
        public void prepareSuccessView(NearbyFiresOutputData data) {
            this.output = data;
            this.error = null;
        }

        @Override
        public void prepareFailView(String message) {
            this.error = message;
            this.output = null;
        }
    }
}
