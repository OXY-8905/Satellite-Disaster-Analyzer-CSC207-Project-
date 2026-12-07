package data_access;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import entity.FireDetection;
import use_case.shared.DataUnavailableException;

/**
 * Turns a FIRMS CSV response into fire detections (Single Responsibility:
 * fetching and parsing are separate classes). Owner: Hamza.
 *
 * <p>Columns are found by header name, so extra or reordered columns do not matter. A response
 * without the position and time columns (for example FIRMS's plain-text "Invalid MAP_KEY" reply)
 * is an error; a single damaged data row is skipped.</p>
 */
public class FirmsCsvParser {

    private static final String LATITUDE = "latitude";
    private static final String LONGITUDE = "longitude";
    private static final String DATE = "acq_date";
    private static final String TIME = "acq_time";
    private static final String CONFIDENCE = "confidence";
    private static final String POWER = "frp";

    private static final int MAX_ERROR_TEXT = 80;
    private static final int MINUTES_PER_HOUR_DIGITS = 100;

    /**
     * Parses a CSV response.
     *
     * @param csv the response body, header row first
     * @return one detection per data row; empty if there are no data rows
     * @throws DataUnavailableException if the header row lacks the required columns
     */
    public List<FireDetection> parse(String csv) {
        final List<FireDetection> detections = new ArrayList<>();
        if (csv == null || csv.isBlank()) {
            return detections;
        }
        final String[] lines = csv.strip().split("\\R");
        final Map<String, Integer> columns = columnsOf(lines[0]);
        for (String required : List.of(LATITUDE, LONGITUDE, DATE, TIME)) {
            if (!columns.containsKey(required)) {
                final String text = lines[0].length() > MAX_ERROR_TEXT
                    ? lines[0].substring(0, MAX_ERROR_TEXT) : lines[0];
                throw new DataUnavailableException("FIRMS sent an unexpected response: " + text);
            }
        }
        for (int i = 1; i < lines.length; i++) {
            if (lines[i].isBlank()) {
                continue;
            }
            try {
                detections.add(parseRow(lines[i].split(",", -1), columns));
            } catch (NumberFormatException | DateTimeException | IndexOutOfBoundsException ex) {
                // Skip one damaged row rather than lose every fire.
                continue;
            }
        }
        return detections;
    }

    private static Map<String, Integer> columnsOf(String headerLine) {
        final Map<String, Integer> columns = new HashMap<>();
        final String[] names = headerLine.replace("\uFEFF", "").split(",", -1);
        for (int i = 0; i < names.length; i++) {
            columns.put(names[i].trim().toLowerCase(Locale.ROOT), i);
        }
        return columns;
    }

    private static FireDetection parseRow(String[] cells, Map<String, Integer> columns) {
        final double latitude = Double.parseDouble(cells[columns.get(LATITUDE)].trim());
        final double longitude = Double.parseDouble(cells[columns.get(LONGITUDE)].trim());
        final LocalDate date = LocalDate.parse(cells[columns.get(DATE)].trim());
        // acq_time is HHMM without a leading zero for early hours: "42" means 00:42.
        final int hhmm = Integer.parseInt(cells[columns.get(TIME)].trim());
        final LocalDateTime when = LocalDateTime.of(date,
            LocalTime.of(hhmm / MINUTES_PER_HOUR_DIGITS, hhmm % MINUTES_PER_HOUR_DIGITS));
        final String confidence = columns.containsKey(CONFIDENCE)
            ? confidenceLabel(cells[columns.get(CONFIDENCE)]) : "unknown";
        final String powerText = columns.containsKey(POWER) ? cells[columns.get(POWER)].trim() : "";
        final double power = powerText.isEmpty() ? 0 : Double.parseDouble(powerText);
        return new FireDetection(latitude, longitude, when, confidence, power);
    }

    /** VIIRS uses the letters l, n, h; MODIS uses 0-100. Letters become words, numbers stay. */
    private static String confidenceLabel(String raw) {
        final String text = raw.trim().toLowerCase(Locale.ROOT);
        return switch (text) {
            case "l" -> "low";
            case "n" -> "nominal";
            case "h" -> "high";
            default -> text.isEmpty() ? "unknown" : text;
        };
    }
}
