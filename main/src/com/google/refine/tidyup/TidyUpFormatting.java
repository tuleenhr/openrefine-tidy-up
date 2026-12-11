
package com.google.refine.tidyup;

import java.io.IOException;

/**
 * Shared input handling for Tidy Up formatters. Callers skip blanks before interpreting a null result as unsupported.
 */
public final class TidyUpFormatting {

    @FunctionalInterface
    public interface Formatter {

        /**
         * @return formatted text on success, even if identical to the input, or null if unsupported or uncertain
         * @throws IOException
         *             if a required service fails; this is not a per-cell formatting result
         */
        String format(String value) throws IOException;
    }

    private TidyUpFormatting() {
    }

    // [START] Apply the same blank policy before previewing or transforming any supported type
    public static boolean isBlank(Object value) {
        return value == null || (value instanceof String && ((String) value).isBlank());
    }

    /**
     * Formats a nonblank cell without changing its type to make it parseable. Call {@link #isBlank(Object)} first.
     *
     * @return formatted text, including text equal to the input, or null for unsupported/uncertain input
     * @throws IllegalArgumentException
     *             if a caller fails to skip a blank value
     * @throws IOException
     *             if the formatter's required service fails
     */
    public static String formatNonBlank(Object value, Formatter formatter) throws IOException {
        if (isBlank(value)) {
            throw new IllegalArgumentException("Skip blank values before formatting");
        }
        if (!(value instanceof String)) {
            return null;
        }
        return formatter.format((String) value);
    }
    // [END]
}
