
package com.google.refine.tidyup;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

import com.google.refine.browsing.Engine;
import com.google.refine.browsing.RowVisitor;
import com.google.refine.model.Cell;
import com.google.refine.model.Project;
import com.google.refine.model.Row;

/**
 * Works out what type of data a column holds, from a random sample of its cells read by Duckling.
 */
public class TidyUpDetector {

    public static final String TYPE_DATE = "date";
    public static final String TYPE_PRICE = "price";
    public static final String TYPE_TEMPERATURE = "temperature";
    public static final String TYPE_UNSUPPORTED = "unsupported";

    static final int SAMPLE_SIZE = 20;
    static final int THRESHOLD_PERCENT = 80;

    /**
     * Picks up to {@link #SAMPLE_SIZE} non-blank text cells at random from the column, only from the rows the engine's
     * filter lets through.
     */
    public static List<String> sampleCells(Project project, Engine engine, int cellIndex, Random random) {
        // [START] Collect every non-blank text cell in the filtered rows
        List<String> values = new ArrayList<>();
        engine.getAllFilteredRows().accept(project, new RowVisitor() {

            @Override
            public void start(Project project) {
            }

            @Override
            public boolean visit(Project project, int rowIndex, Row row) {
                Cell cell = row.getCell(cellIndex);
                if (cell != null && cell.value instanceof String text && !text.isBlank()) {
                    values.add(text);
                }
                return false;
            }

            @Override
            public void end(Project project) {
            }
        });
        // [END]

        Collections.shuffle(values, random);
        return new ArrayList<>(values.subList(0, Math.min(SAMPLE_SIZE, values.size())));
    }

    /**
     * Detects a supported type when at least {@link #THRESHOLD_PERCENT}% of the sample can be read as that type. Dates
     * take precedence, then temperatures, then prices. An empty sample is unsupported.
     *
     * @throws IOException
     *             if Duckling can't be reached
     */
    public static String detectType(List<String> sample, DucklingClient client) throws IOException {
        return detectType(sample, TidyUpOptions.DEFAULT, client);
    }

    /**
     * Same as {@link #detectType(List, DucklingClient)}, reading dates day-first or month-first as the user chose in
     * {@code options}.
     */
    public static String detectType(List<String> sample, TidyUpOptions options, DucklingClient client)
            throws IOException {
        if (sample.isEmpty()) {
            return TYPE_UNSUPPORTED;
        }

        // [START] Ask Duckling once per cell and count the cells read as each type. Prices count only if Tidy Up could
        // change them. Temperature replies also match in en_GB and en_US, so the same reply serves every type
        int dateCount = 0;
        int temperatureCount = 0;
        int priceCount = 0;
        for (String text : sample) {
            List<DucklingEntity> entities = client.parse(text, options.locale());
            if (isFullDate(text, entities)) {
                dateCount++;
            }
            if (PriceFormatter.parsePrice(text, entities) != null) {
                priceCount++;
            }
            if (TemperatureFormatter.parseTemperature(text, entities) != null) {
                temperatureCount++;
            }
        }
        // [END]

        // Dates retain priority; temperatures beat prices because Duckling also reads "22 C" as cents
        if (reachesThreshold(dateCount, sample.size())) {
            return TYPE_DATE;
        }
        if (reachesThreshold(temperatureCount, sample.size())) {
            return TYPE_TEMPERATURE;
        }
        if (reachesThreshold(priceCount, sample.size())) {
            return TYPE_PRICE;
        }
        return TYPE_UNSUPPORTED;
    }

    // Compared with whole numbers so e.g. 16 of 20 is exactly 80%, with no rounding error
    private static boolean reachesThreshold(int count, int sampleSize) {
        return count * 100 >= sampleSize * THRESHOLD_PERCENT;
    }

    /**
     * Whether Tidy Up would rewrite this cell as a date: the same check the formatter makes (one day-grain date that is
     * the whole cell and has a year), so a column of e.g. "Paid on Mar 5, 2026" isn't detected as dates.
     */
    private static boolean isFullDate(String text, List<DucklingEntity> entities) {
        return TidyUpFormatter.formatDate(text, entities, TidyUpFormatter.DATE_PRESETS.get(0)) != null;
    }
}
