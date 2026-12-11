
package com.google.refine.tidyup;

import static com.google.refine.tidyup.PriceFormatter.CODE_AFTER;
import static com.google.refine.tidyup.PriceFormatter.CODE_BEFORE;
import static com.google.refine.tidyup.PriceFormatter.EUROPEAN;
import static com.google.refine.tidyup.PriceFormatter.SYMBOL;
import static com.google.refine.tidyup.PriceFormatter.SYMBOL_THOUSANDS;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertThrows;

import java.io.IOException;
import java.math.BigDecimal;
import java.util.List;

import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

/**
 * Every Duckling result here is copied from real Duckling (rasa/duckling, locale en_US).
 */
public class PriceFormatterTests {

    private static DucklingEntity money(String body, String value, String unit) {
        return new DucklingEntity("amount-of-money", value, null, body, unit);
    }

    private static ParsedPrice price(String amount, String currency) {
        return new ParsedPrice(new BigDecimal(amount), currency);
    }

    @DataProvider
    public Object[][] prices() {
        return new Object[][] {
                { "$12", List.of(money("$12", "12", "$")), price("12", "USD") },
                { "12.50 EUR", List.of(money("12.50 EUR", "12.5", "EUR")), price("12.5", "EUR") },
                { "€12.50", List.of(money("€12.50", "12.5", "EUR")), price("12.5", "EUR") },
                { "USD 12.00", List.of(money("USD 12.00", "12", "USD")), price("12", "USD") },
                { "twelve dollars", List.of(money("twelve dollars", "12", "$")), price("12", "USD") },
                { "£5", List.of(money("£5", "5", "£")), price("5", "GBP") },
                { "50 cents", List.of(money("50 cents", "50", "cent")), price("0.50", "USD") },
                { "12 riyal", List.of(money("12 riyal", "12", "riyal")), price("12", "SAR") },
                { "12 dirham", List.of(money("12 dirham", "12", "AED")), price("12", "AED") },
                { "12 dinar", List.of(money("12 dinar", "12", "dinar")), price("12", "DZD") },
                { "12 rial", List.of(money("12 rial", "12", "rial")), price("12", "IRR") },
                { "¥1000", List.of(money("¥1000", "1000", "JPY")), price("1000", "JPY") },
                { "$1,234.00", List.of(money("$1,234.00", "1234", "$")), price("1234", "USD") },
                { "$1.5M", List.of(money("$1.5M", "1500000", "$")), price("1500000", "USD") },
                { "$12.999", List.of(money("$12.999", "12.999", "$")), price("12.999", "USD") },
                // Duckling's body leaves out the spaces around the price
                { "  $12  ", List.of(money("$12", "12", "$")), price("12", "USD") },
        };
    }

    @Test(dataProvider = "prices")
    public void readsPrice(String text, List<DucklingEntity> entities, ParsedPrice expected) {
        assertEquals(PriceFormatter.parsePrice(text, entities), expected);
    }

    @DataProvider
    public Object[][] leftUnchanged() {
        return new Object[][] {
                // Negative and accounting amounts: Duckling drops the sign, so it only matches part of the cell
                { "-$5", List.of(money("$5", "5", "$")) },
                { "($5.00)", List.of(money("$5.00", "5", "$")) },
                // Ranges and intervals
                { "$12-15", List.of(money("$12", "12", "$"),
                        new DucklingEntity("amount-of-money", null, null, "12-15", null),
                        new DucklingEntity("time", "2026-12-15T00:00:00.000-08:00", "day", "12-15", null)) },
                { "under $20", List.of(new DucklingEntity("amount-of-money", null, null, "under $20", null)) },
                // Duckling doesn't know "B", so it matches only "$1.5"
                { "$1.5B", List.of(money("$1.5", "1.5", "$")) },
                // A number with no currency, and text that isn't money
                { "12", List.of(new DucklingEntity("number", "12", null, "12", null)) },
                { "free", List.of() },
                { "N/A", List.of() },
                // "bucks": Duckling's currency is "unknown" (whether to read it as USD isn't decided yet)
                { "10 bucks", List.of(money("10 bucks", "10", "unknown")) },
                // A decimal comma in en_US: Duckling reads "12" and "50 €" separately
                { "12,50 €", List.of(new DucklingEntity("number", "12", null, "12", null), money("50 €", "50", "EUR")) },
        };
    }

    @Test(dataProvider = "leftUnchanged")
    public void leavesCellUnchanged(String text, List<DucklingEntity> entities) {
        assertNull(PriceFormatter.parsePrice(text, entities));
    }

    @Test
    public void asksDucklingWithTheGivenLocale() throws Exception {
        FakeDucklingClient fake = new FakeDucklingClient();
        fake.setPriceResult("12.50 EUR", "12.5", "EUR");

        assertEquals(PriceFormatter.parsePrice("12.50 EUR", "en_US", fake), price("12.5", "EUR"));
        assertEquals(fake.getRequests(), List.of(new FakeDucklingClient.Request("12.50 EUR", "en_US")));
    }

    @Test
    public void hasTheFivePresetsInOrder() {
        assertEquals(PriceFormatter.PRICE_PRESETS,
                List.of("$1234.00", "1234.00 USD", "USD 1234.00", "$1,234.00", "1.234,00 €"));
    }

    @DataProvider
    public Object[][] formats() {
        return new Object[][] {
                // The brief's examples
                { "12", "USD", SYMBOL, "$12.00" },
                { "12.5", "EUR", SYMBOL, "€12.50" },
                { "12", "USD", CODE_AFTER, "12.00 USD" },
                { "12.5", "EUR", CODE_AFTER, "12.50 EUR" },
                { "12", "USD", CODE_BEFORE, "USD 12.00" },
                { "12.5", "EUR", CODE_BEFORE, "EUR 12.50" },
                { "1234", "USD", SYMBOL_THOUSANDS, "$1,234.00" },
                { "1500000", "USD", SYMBOL_THOUSANDS, "$1,500,000.00" },
                { "12.5", "EUR", EUROPEAN, "12,50 €" },
                { "1234", "EUR", EUROPEAN, "1.234,00 €" },
                // Thousands separators only between groups of three
                { "123", "USD", SYMBOL_THOUSANDS, "$123.00" },
                { "123456", "USD", SYMBOL_THOUSANDS, "$123,456.00" },
                { "1234567.5", "EUR", EUROPEAN, "1.234.567,50 €" },
                { "1234", "USD", SYMBOL, "$1234.00" },
                // Only $ € £ ¥ are symbols; every other currency shows its code
                { "12", "GBP", SYMBOL, "£12.00" },
                { "12", "SAR", SYMBOL, "SAR 12.00" },
                { "1234", "AED", SYMBOL_THOUSANDS, "AED 1,234.00" },
                { "12", "SAR", EUROPEAN, "12,00 SAR" },
                { "12", "AUD", SYMBOL, "AUD 12.00" },
                // JPY and KRW have no decimals
                { "1000", "JPY", SYMBOL, "¥1000" },
                { "1000", "JPY", SYMBOL_THOUSANDS, "¥1,000" },
                { "1000", "JPY", EUROPEAN, "1.000 ¥" },
                { "1000", "KRW", CODE_AFTER, "1000 KRW" },
                { "1234.5", "JPY", SYMBOL, "¥1235" },
                // Rounding is half-up to 2 decimals
                { "12.345", "USD", SYMBOL, "$12.35" },
                { "12.344", "USD", SYMBOL, "$12.34" },
                { "12.999", "USD", SYMBOL, "$13.00" },
                { "0.005", "USD", SYMBOL, "$0.01" },
                { "0.50", "USD", SYMBOL, "$0.50" },
        };
    }

    @Test(dataProvider = "formats")
    public void formatsPrice(String amount, String currency, String preset, String expected) {
        assertEquals(PriceFormatter.formatPrice(new BigDecimal(amount), currency, preset), expected);
    }

    @Test
    public void rejectsAFormatThatIsNotAPreset() {
        assertThrows(IllegalArgumentException.class,
                () -> PriceFormatter.formatPrice(new BigDecimal("12"), "USD", "yyyy-MM-dd"));
    }

    // [START] One cell at a time, as preview and apply do; Duckling's results are copied from real replies (en_US)
    @Test
    public void tidiesPriceKeepingItsCurrency() throws Exception {
        FakeDucklingClient fake = new FakeDucklingClient();
        fake.setPriceResult("12.50 EUR", "12.5", "EUR");

        assertEquals(PriceFormatter.tidyUpPrice("12.50 EUR", SYMBOL_THOUSANDS, TidyUpOptions.DEFAULT, fake), "€12.50");
    }

    @Test
    public void returnsTextAlreadyInTheChosenPreset() throws Exception {
        FakeDucklingClient fake = new FakeDucklingClient();
        fake.setPriceResult("$1,234.00", "1234", "$");
        fake.setPriceResult("SAR 12.00", "12", "SAR");

        assertEquals(PriceFormatter.tidyUpPrice("$1,234.00", SYMBOL_THOUSANDS, TidyUpOptions.DEFAULT, fake),
                "$1,234.00");
        assertEquals(PriceFormatter.tidyUpPrice("SAR 12.00", SYMBOL, TidyUpOptions.DEFAULT, fake), "SAR 12.00");
    }

    @Test
    public void leavesNonPricesUnchanged() throws Exception {
        assertNull(PriceFormatter.tidyUpPrice("free", SYMBOL, TidyUpOptions.DEFAULT, new FakeDucklingClient()));
    }

    @Test
    public void readsPricesInUsEnglishEvenWhenDatesAreDayFirst() throws Exception {
        // Which locale prices use isn't decided yet; until it is, the date toggle doesn't change how prices are read
        FakeDucklingClient fake = new FakeDucklingClient();
        fake.setPriceResult("$12", "12", "$");

        PriceFormatter.tidyUpPrice("$12", SYMBOL, new TidyUpOptions(true, null, null), fake);

        assertEquals(fake.getRequests(), List.of(new FakeDucklingClient.Request("$12", "en_US")));
    }

    @Test
    public void throwsWhenDucklingCannotBeReached() {
        FakeDucklingClient fake = new FakeDucklingClient();
        fake.setFailure(new IOException("Connection refused"));

        assertThrows(IOException.class,
                () -> PriceFormatter.tidyUpPrice("$12", SYMBOL, TidyUpOptions.DEFAULT, fake));
    }
    // [END]
}
