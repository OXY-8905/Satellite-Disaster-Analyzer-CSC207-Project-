package data_access;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;

import entity.FireDetection;
import use_case.shared.DataUnavailableException;

/**
 * Parses a saved FIRMS response from src/test/resources/firms. Owner: Hamza.
 */
class FirmsCsvParserTest {

  private final FirmsCsvParser parser = new FirmsCsvParser();

  private static String sample() throws IOException {
    try (InputStream in = FirmsCsvParserTest.class.getResourceAsStream("/firms/sample.csv")) {
      return new String(in.readAllBytes(), StandardCharsets.UTF_8);
    }
  }

  @Test
  void parsesOneDetectionPerDataRow() throws IOException {
    assertEquals(3, parser.parse(sample()).size());
  }

  @Test
  void readsPositionTimeConfidenceAndPower() throws IOException {
    final FireDetection first = parser.parse(sample()).get(0);

    assertEquals(51.4, first.latitude(), 1e-9);
    assertEquals(-97.5, first.longitude(), 1e-9);
    assertEquals(LocalDateTime.of(2024, 7, 22, 8, 42), first.detectedAt());
    assertEquals("nominal", first.confidence());
    assertEquals(12.4, first.radiativePowerMw(), 1e-9);
  }

  @Test
  void timeWithoutLeadingZeroIsPadded() throws IOException {
    // acq_time "42" means 00:42, and "2012" means 20:12.
    final List<FireDetection> all = parser.parse(sample());

    assertEquals(LocalDateTime.of(2024, 7, 22, 20, 12), all.get(1).detectedAt());
    assertEquals(LocalDateTime.of(2024, 7, 23, 0, 42), all.get(2).detectedAt());
  }

  @Test
  void viirsConfidenceLettersBecomeWords() throws IOException {
    final List<FireDetection> all = parser.parse(sample());

    assertEquals("nominal", all.get(0).confidence());
    assertEquals("high", all.get(1).confidence());
    assertEquals("low", all.get(2).confidence());
  }

  @Test
  void modisNumericConfidenceIsKept() {
    final String csv = "latitude,longitude,acq_date,acq_time,confidence,frp\n"
        + "51.1,-97.1,2024-07-22,1200,85,20.5\n";

    assertEquals("85", parser.parse(csv).get(0).confidence());
  }

  @Test
  void findsColumnsByNameNotPosition() {
    final String csv = "frp,confidence,acq_time,acq_date,longitude,latitude,extra\n"
        + "7.5,h,1230,2024-07-22,-97.1,51.1,whatever\n";
    final FireDetection fire = parser.parse(csv).get(0);

    assertEquals(51.1, fire.latitude(), 1e-9);
    assertEquals(-97.1, fire.longitude(), 1e-9);
    assertEquals(7.5, fire.radiativePowerMw(), 1e-9);
    assertEquals("high", fire.confidence());
    assertEquals(LocalDateTime.of(2024, 7, 22, 12, 30), fire.detectedAt());
  }

  @Test
  void headerOnlyOrEmptyBodyMeansNoFires() {
    assertTrue(parser.parse("latitude,longitude,acq_date,acq_time,confidence,frp\n").isEmpty());
    assertTrue(parser.parse("").isEmpty());
    assertTrue(parser.parse(null).isEmpty());
  }

  @Test
  void windowsLineEndingsAndBlankLinesAreFine() {
    final String csv = "latitude,longitude,acq_date,acq_time,confidence,frp\r\n"
        + "51.1,-97.1,2024-07-22,1200,h,5\r\n\r\n51.2,-97.2,2024-07-22,1300,h,6\r\n";

    assertEquals(2, parser.parse(csv).size());
  }

  @Test
  void aDamagedRowIsSkippedButTheOthersSurvive() {
    final String csv = "latitude,longitude,acq_date,acq_time,confidence,frp\n"
        + "51.1,-97.1,2024-07-22,1200,h,5\n"
        + "not-a-number,-97.1,2024-07-22,1200,h,5\n"
        + "51.3,-97.3\n"
        + "51.4,-97.4,2024-07-22,1200,h,8\n";

    assertEquals(2, parser.parse(csv).size());
  }

  @Test
  void missingPowerDefaultsToZero() {
    final String csv = "latitude,longitude,acq_date,acq_time,confidence,frp\n"
        + "51.1,-97.1,2024-07-22,1200,h,\n";

    assertEquals(0, parser.parse(csv).get(0).radiativePowerMw(), 1e-9);
  }

  @Test
  void anErrorMessageInsteadOfCsvIsReportedAsUnavailable() {
    // FIRMS answers a bad key with plain text and HTTP 200.
    final DataUnavailableException error = assertThrows(DataUnavailableException.class,
        () -> parser.parse("Invalid MAP_KEY."));

    assertTrue(error.getMessage().contains("Invalid MAP_KEY."));
  }
}