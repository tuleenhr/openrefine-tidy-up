
package com.google.refine.tidyup;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

import org.apache.commons.lang.Validate;

/**
 * Reads whole-cell Fahrenheit/Celsius values and writes them in the selected style, optionally converting units.
 */
public class TemperatureFormatter {

    // [START] Four display styles, illustrated in Celsius; the source or selected target determines the output unit
    public static final String CELSIUS = "C";
    public static final String FAHRENHEIT = "F";
    public static final String SPACED_DEGREES = "22.2 °C";
    public static final String COMPACT_DEGREES = "22.2°C";
    public static final String UNIT_LETTER = "22.2 C";
    public static final String UNIT_NAME = "22.2 degrees Celsius";
    public static final List<String> TEMPERATURE_PRESETS = List.of(
            SPACED_DEGREES, COMPACT_DEGREES, UNIT_LETTER, UNIT_NAME);
    // [END]

    private static final BigDecimal MIN_CELSIUS = new BigDecimal("-273.15");
    private static final BigDecimal MIN_FAHRENHEIT = new BigDecimal("-459.67");

    public static boolean isTemperaturePreset(String preset) {
        return preset != null && TEMPERATURE_PRESETS.contains(preset);
    }

    /**
     * Reads one whole-cell temperature from the real Duckling entities. Unitless values, ranges, partial matches and
     * values below absolute zero are unsupported.
     */
    public static ParsedTemperature parseTemperature(String text, List<DucklingEntity> entities) {
        // [START] Require exactly one temperature covering the whole trimmed cell, with an explicit supported unit
        List<DucklingEntity> temperatures = entities.stream()
                .filter(entity -> "temperature".equals(entity.getDim()))
                .toList();
        if (temperatures.size() != 1) {
            return null;
        }
        DucklingEntity temperature = temperatures.get(0);
        if (!text.strip().equals(temperature.getBody()) || temperature.getValue() == null) {
            return null;
        }
        String unit;
        if ("celsius".equals(temperature.getUnit())) {
            unit = CELSIUS;
        } else if ("fahrenheit".equals(temperature.getUnit())) {
            unit = FAHRENHEIT;
        } else {
            return null;
        }
        // [END]

        // [START] Read the exact numeric value and check its source-unit boundary before rounding
        BigDecimal value;
        try {
            value = new BigDecimal(temperature.getValue());
        } catch (NumberFormatException e) {
            return null;
        }
        return isAboveAbsoluteZero(value, unit) ? new ParsedTemperature(value, unit) : null;
        // [END]
    }

    /**
     * @param value
     *            nonblank text supplied through {@link TidyUpFormatting#formatNonBlank}
     * @return formatted text (even if identical), or null if unsupported/uncertain or unsafe at the required precision
     * @throws IOException
     *             if Duckling cannot be reached; service failure is not an unsupported cell
     */
    public static String tidyUpTemperature(String value, String preset, TidyUpOptions options, DucklingClient client)
            throws IOException {
        // [START] Temperature parsing is independent of the date-order toggle; no target preserves each source unit
        ParsedTemperature temperature = parseTemperature(value, client.parse(value, TidyUpOptions.US_LOCALE));
        return temperature == null ? null
                : formatTemperature(temperature.value(), temperature.unit(), preset, options.getTargetUnit());
        // [END]
    }

    /**
     * Writes one decimal place, rounding half-up only after conversion. A null target keeps the source unit.
     *
     * @return formatted text, or null for an unsupported source value or output that would be below absolute zero
     * @throws IllegalArgumentException
     *             if the preset or target unit is not supported
     */
    public static String formatTemperature(BigDecimal value, String unit, String preset, String targetUnit) {
        Validate.isTrue(isTemperaturePreset(preset), "Unsupported temperature format: " + preset);
        Validate.isTrue(targetUnit == null || isTemperatureUnit(targetUnit), "Unsupported target unit: " + targetUnit);
        if (value == null || !isTemperatureUnit(unit) || !isAboveAbsoluteZero(value, unit)) {
            return null;
        }

        // [START] Convert with decimal arithmetic; division by nine performs the final one-decimal rounding
        String outputUnit = targetUnit == null ? unit : targetUnit;
        BigDecimal rounded;
        if (unit.equals(outputUnit)) {
            rounded = value.setScale(1, RoundingMode.HALF_UP);
        } else if (CELSIUS.equals(unit)) {
            rounded = value.multiply(BigDecimal.valueOf(9)).divide(BigDecimal.valueOf(5))
                    .add(BigDecimal.valueOf(32)).setScale(1, RoundingMode.HALF_UP);
        } else {
            rounded = value.subtract(BigDecimal.valueOf(32)).multiply(BigDecimal.valueOf(5))
                    .divide(BigDecimal.valueOf(9), 1, RoundingMode.HALF_UP);
        }
        if (!isAboveAbsoluteZero(rounded, outputUnit)) {
            return null;
        }
        // [END]

        // [START] Apply the chosen display style without changing which unit the caller selected
        String number = rounded.toPlainString();
        switch (preset) {
            case SPACED_DEGREES:
                return number + " °" + outputUnit;
            case COMPACT_DEGREES:
                return number + "°" + outputUnit;
            case UNIT_LETTER:
                return number + " " + outputUnit;
            case UNIT_NAME:
                return number + " degrees " + (CELSIUS.equals(outputUnit) ? "Celsius" : "Fahrenheit");
            default:
                throw new IllegalArgumentException("Unsupported temperature format: " + preset);
        }
        // [END]
    }

    public static boolean isTemperatureUnit(String unit) {
        return CELSIUS.equals(unit) || FAHRENHEIT.equals(unit);
    }

    private static boolean isAboveAbsoluteZero(BigDecimal value, String unit) {
        return value.compareTo(CELSIUS.equals(unit) ? MIN_CELSIUS : MIN_FAHRENHEIT) >= 0;
    }
}
