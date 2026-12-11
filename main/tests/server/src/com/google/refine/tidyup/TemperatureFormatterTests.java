
package com.google.refine.tidyup;

import static com.google.refine.tidyup.TemperatureFormatter.CELSIUS;
import static com.google.refine.tidyup.TemperatureFormatter.COMPACT_DEGREES;
import static com.google.refine.tidyup.TemperatureFormatter.FAHRENHEIT;
import static com.google.refine.tidyup.TemperatureFormatter.SPACED_DEGREES;
import static com.google.refine.tidyup.TemperatureFormatter.UNIT_LETTER;
import static com.google.refine.tidyup.TemperatureFormatter.UNIT_NAME;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertSame;
import static org.testng.Assert.assertThrows;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.expectThrows;

import java.io.IOException;
import java.math.BigDecimal;
import java.util.List;

import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

/**
 * Duckling entities below are copied from real rasa/duckling replies in en_US, captured on 2026-12-09.
 */
public class TemperatureFormatterTests {

    private static DucklingEntity temperature(String body, String value, String unit) {
        return new DucklingEntity("temperature", value, null, body, unit);
    }

    private static ParsedTemperature parsed(String value, String unit) {
        return new ParsedTemperature(new BigDecimal(value), unit);
    }

    @DataProvider
    public Object[][] temperatures() {
        return new Object[][] {
                { "72°F", List.of(temperature("72°F", "72", "fahrenheit")), parsed("72", FAHRENHEIT) },
                { "22 C", List.of(temperature("22 C", "22", "celsius"),
                        new DucklingEntity("amount-of-money", "22", null, "22 C", "cent")), parsed("22", CELSIUS) },
                { "22.25°C", List.of(temperature("22.25°C", "22.25", "celsius")), parsed("22.25", CELSIUS) },
                { "-40°F", List.of(temperature("-40°F", "-40", "fahrenheit")), parsed("-40", FAHRENHEIT) },
                { "-40°C", List.of(temperature("-40°C", "-40", "celsius")), parsed("-40", CELSIUS) },
                { " 22 C ", List.of(temperature("22 C", "22", "celsius"),
                        new DucklingEntity("amount-of-money", "22", null, "22 C", "cent")), parsed("22", CELSIUS) },
                { "22.2 °C", List.of(temperature("22.2 °C", "22.2", "celsius")), parsed("22.2", CELSIUS) },
                { "22.2°C", List.of(temperature("22.2°C", "22.2", "celsius")), parsed("22.2", CELSIUS) },
                { "22.2 C", List.of(temperature("22.2 C", "22.2", "celsius"),
                        new DucklingEntity("amount-of-money", "22.2", null, "22.2 C", "cent")), parsed("22.2", CELSIUS) },
                { "22.2 degrees Celsius", List.of(temperature("22.2 degrees Celsius", "22.2", "celsius")),
                        parsed("22.2", CELSIUS) },
                { "22.2 °F", List.of(temperature("22.2 °F", "22.2", "fahrenheit")), parsed("22.2", FAHRENHEIT) },
                { "22.2°F", List.of(temperature("22.2°F", "22.2", "fahrenheit")), parsed("22.2", FAHRENHEIT) },
                { "22.2 F", List.of(temperature("22.2 F", "22.2", "fahrenheit")), parsed("22.2", FAHRENHEIT) },
                { "22.2 degrees Fahrenheit", List.of(temperature("22.2 degrees Fahrenheit", "22.2", "fahrenheit")),
                        parsed("22.2", FAHRENHEIT) },
        };
    }

    @Test(dataProvider = "temperatures")
    public void testReadsWholeCellTemperature(String text, List<DucklingEntity> entities, ParsedTemperature expected) {
        assertEquals(TemperatureFormatter.parseTemperature(text, entities), expected);
    }

    @DataProvider
    public Object[][] unsupported() {
        return new Object[][] {
                { "72 degrees", List.of(temperature("72 degrees", "72", "degree")) },
                { "20-25°C", List.of(temperature("20-25°C", null, null)) },
                { "-273.16°C", List.of(temperature("-273.16°C", "-273.16", "celsius")) },
                { "-459.68°F", List.of(temperature("-459.68°F", "-459.68", "fahrenheit")) },
                { "hot", List.of() },
                { "Room: 22°C", List.of(temperature("22°C", "22", "celsius")) },
                { "-40", List.of(new DucklingEntity("number", "-40", null, "-40", null)) },
        };
    }

    @Test(dataProvider = "unsupported")
    public void testLeavesUnsupportedValuesUnchanged(String text, List<DucklingEntity> entities) {
        assertNull(TemperatureFormatter.parseTemperature(text, entities));
    }

    @DataProvider
    public Object[][] presets() {
        return new Object[][] {
                { CELSIUS, SPACED_DEGREES, "22.2 °C" },
                { CELSIUS, COMPACT_DEGREES, "22.2°C" },
                { CELSIUS, UNIT_LETTER, "22.2 C" },
                { CELSIUS, UNIT_NAME, "22.2 degrees Celsius" },
                { FAHRENHEIT, SPACED_DEGREES, "22.2 °F" },
                { FAHRENHEIT, COMPACT_DEGREES, "22.2°F" },
                { FAHRENHEIT, UNIT_LETTER, "22.2 F" },
                { FAHRENHEIT, UNIT_NAME, "22.2 degrees Fahrenheit" },
        };
    }

    @Test(dataProvider = "presets")
    public void testEachStylePreservesTheSourceUnit(String unit, String preset, String expected) {
        assertEquals(TemperatureFormatter.formatTemperature(new BigDecimal("22.2"), unit, preset, null), expected);
    }

    @DataProvider
    public Object[][] conversions() {
        return new Object[][] {
                { "72", FAHRENHEIT, CELSIUS, "22.2 °C" },
                { "22", CELSIUS, FAHRENHEIT, "71.6 °F" },
                { "32", FAHRENHEIT, CELSIUS, "0.0 °C" },
                { "100", CELSIUS, FAHRENHEIT, "212.0 °F" },
                { "212", FAHRENHEIT, CELSIUS, "100.0 °C" },
                { "-40", CELSIUS, FAHRENHEIT, "-40.0 °F" },
                { "-40", FAHRENHEIT, CELSIUS, "-40.0 °C" },
                { "72", FAHRENHEIT, FAHRENHEIT, "72.0 °F" },
                { "22.25", CELSIUS, null, "22.3 °C" },
                { "-1.25", CELSIUS, null, "-1.3 °C" },
                { "-0.04", CELSIUS, null, "0.0 °C" },
                { "0.04", CELSIUS, FAHRENHEIT, "32.1 °F" },
                { "32.08", FAHRENHEIT, CELSIUS, "0.0 °C" },
        };
    }

    @Test(dataProvider = "conversions")
    public void testConversionAndHalfUpRounding(String value, String unit, String target, String expected) {
        assertEquals(TemperatureFormatter.formatTemperature(new BigDecimal(value), unit, SPACED_DEGREES, target), expected);
    }

    @Test
    public void testRoundingMustNotProduceBelowAbsoluteZero() {
        assertNull(TemperatureFormatter.formatTemperature(new BigDecimal("-273.15"), CELSIUS, SPACED_DEGREES, null));
        assertNull(TemperatureFormatter.formatTemperature(new BigDecimal("-459.67"), FAHRENHEIT, SPACED_DEGREES, null));
        assertNull(TemperatureFormatter.formatTemperature(new BigDecimal("-273.14"), CELSIUS, SPACED_DEGREES, FAHRENHEIT));
        assertEquals(TemperatureFormatter.formatTemperature(new BigDecimal("-273.1"), CELSIUS, SPACED_DEGREES, FAHRENHEIT),
                "-459.6 °F");
    }

    @Test
    public void testNoConversionByDefaultAndDayFirstDoesNotChangeTemperatureLocale() throws Exception {
        FakeDucklingClient fake = new FakeDucklingClient();
        fake.setResult("72°F", temperature("72°F", "72", "fahrenheit"));

        assertEquals(TemperatureFormatter.tidyUpTemperature("72°F", SPACED_DEGREES, TidyUpOptions.DEFAULT, fake), "72.0 °F");
        assertEquals(TemperatureFormatter.tidyUpTemperature("72°F", SPACED_DEGREES,
                new TidyUpOptions(true, null, CELSIUS), fake), "22.2 °C");
        assertEquals(fake.getRequests(), List.of(
                new FakeDucklingClient.Request("72°F", "en_US"),
                new FakeDucklingClient.Request("72°F", "en_US")));
    }

    @Test
    public void testAlreadyFormattedTextIsSuccessful() throws Exception {
        FakeDucklingClient fake = new FakeDucklingClient();
        fake.setResult("22.2 °C", temperature("22.2 °C", "22.2", "celsius"));

        assertEquals(TemperatureFormatter.tidyUpTemperature("22.2 °C", SPACED_DEGREES, TidyUpOptions.DEFAULT, fake), "22.2 °C");
    }

    @Test
    public void testServiceFailureIsNotUnsupportedInput() {
        FakeDucklingClient fake = new FakeDucklingClient();
        IOException failure = new IOException("Connection refused");
        fake.setFailure(failure);

        assertSame(expectThrows(IOException.class,
                () -> TemperatureFormatter.tidyUpTemperature("72°F", SPACED_DEGREES, TidyUpOptions.DEFAULT, fake)), failure);
    }

    @Test
    public void testRejectsUnknownPresetAndTargetUnit() {
        assertThrows(IllegalArgumentException.class,
                () -> TemperatureFormatter.formatTemperature(BigDecimal.ZERO, CELSIUS, "custom", null));
        assertThrows(IllegalArgumentException.class,
                () -> TemperatureFormatter.formatTemperature(BigDecimal.ZERO, CELSIUS, SPACED_DEGREES, "K"));
        for (String preset : TemperatureFormatter.TEMPERATURE_PRESETS) {
            assertTrue(TemperatureFormatter.isTemperaturePreset(preset));
        }
    }
}
