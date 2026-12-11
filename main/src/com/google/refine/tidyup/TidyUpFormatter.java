
package com.google.refine.tidyup;

import java.io.IOException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Turns what Duckling found in a cell into the format the user picked. Tidy Up's operation and preview both use this,
 * so the preview always matches what Apply does.
 */
public class TidyUpFormatter {

    public static final List<String> DATE_PRESETS = List.of("yyyy-MM-dd", "MM/dd/yyyy", "dd/MM/yyyy", "MMMM d, yyyy",
            "dd-MM-yyyy", "dd.MM.yyyy");

    // [START] Build each preset's formatter once; DateTimeFormatter is immutable, so every cell and thread can share it
    private static final Map<String, DateTimeFormatter> DATE_FORMATTERS = DATE_PRESETS.stream()
            .collect(Collectors.toMap(preset -> preset, preset -> DateTimeFormatter.ofPattern(preset, Locale.US)));
    // [END]

    private static final Pattern NUMBER = Pattern.compile("\\d+");

    public static boolean isDatePreset(String format) {
        return format != null && DATE_PRESETS.contains(format);
    }

    /**
     * Works out what Tidy Up writes into one cell when reformatting dates.
     *
     * @param value
     *            nonblank text supplied through {@link TidyUpFormatting#formatNonBlank}
     * @param format
     *            one of {@link #DATE_PRESETS}
     * @return formatted text, even if identical to the input, or null if unsupported or uncertain
     * @throws IOException
     *             if Duckling can't be reached
     */
    public static String tidyUpDate(String value, String format, DucklingClient client) throws IOException {
        return tidyUpDate(value, format, TidyUpOptions.DEFAULT, client);
    }

    /**
     * Same as {@link #tidyUpDate(String, String, DucklingClient)}, with the choices the user made in the dialog.
     * Duckling reads the date day-first or month-first, as {@link TidyUpOptions#locale()} says.
     */
    public static String tidyUpDate(String value, String format, TidyUpOptions options, DucklingClient client)
            throws IOException {
        // [START] Report successful formatting separately from unsupported input, including successful no-ops
        return formatDate(value, client.parse(value, options.locale()), format);
        // [END]
    }

    /**
     * @param text
     *            the cell's text that Duckling read
     * @param format
     *            one of {@link #DATE_PRESETS}
     * @return the date written in the given format, or null if the cell should be left unchanged
     */
    public static String formatDate(String text, List<DucklingEntity> entities, String format) {
        // [START] Keep only cells where Duckling found exactly one date with a full day, month and year
        List<DucklingEntity> dates = entities.stream()
                .filter(entity -> "time".equals(entity.getDim()))
                .toList();
        if (dates.size() != 1 || !"day".equals(dates.get(0).getGrain())) {
            return null;
        }
        // [END]

        // [START] Only rewrite a date that is the whole cell and has a year; with no body, leave the cell unchanged
        if (!text.strip().equals(dates.get(0).getBody()) || !containsYear(text)) {
            return null;
        }
        // [END]

        // [START] Read Duckling's calendar date, ignoring its time zone; leave the cell unchanged if it's unreadable
        String value = dates.get(0).getValue();
        if (value == null) {
            return null;
        }
        LocalDate date;
        try {
            date = OffsetDateTime.parse(value).toLocalDate();
        } catch (DateTimeParseException e) {
            return null;
        }
        // [END]

        // [START] Write the date in the chosen format
        return date.format(DATE_FORMATTERS.get(format));
        // [END]
    }

    /**
     * Whether the text writes a year: a 4-digit number ("2026"), or at least three numbers ("03/05/26"). Duckling fills
     * in a year for dates without one, such as "Mar 5", so its reply can't tell us this.
     */
    static boolean containsYear(String text) {
        List<String> numbers = NUMBER.matcher(text).results().map(MatchResult::group).toList();
        return numbers.size() >= 3 || numbers.stream().anyMatch(number -> number.length() == 4);
    }
}
