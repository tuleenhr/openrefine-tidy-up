
package com.google.refine.tidyup;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertThrows;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.expectThrows;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

public class PriceConverterTests {

    private FakeDucklingClient duckling;
    private FakeRatesClient rates;
    private PriceConverter converter;

    @BeforeMethod
    public void setUp() {
        // Real Duckling (en_US) replies
        duckling = new FakeDucklingClient();
        duckling.setPriceResult("$12", "12", "$");
        duckling.setPriceResult("12.50 EUR", "12.5", "EUR");
        duckling.setPriceResult("€3", "3", "EUR");
        duckling.setPriceResult("12 riyal", "12", "riyal");
        duckling.setPriceResult("12 dinar", "12", "dinar");
        rates = new FakeRatesClient();
        converter = new PriceConverter("USD", Map.of(), rates);
    }

    @Test
    public void testConvertsWithTheRateAndRoundsInThePreset() throws Exception {
        // 12.50 × 1.0866 = 13.5825
        assertEquals(converter.convert("12.50 EUR", PriceFormatter.SYMBOL_THOUSANDS, duckling), "$13.58");
        // 12 × 0.26667 = 3.20004
        assertEquals(converter.convert("12 riyal", PriceFormatter.CODE_AFTER, duckling), "3.20 USD");
    }

    @Test
    public void testPriceAlreadyInTheTargetIsOnlyReformatted() throws Exception {
        assertEquals(converter.convert("$12", PriceFormatter.CODE_BEFORE, duckling), "USD 12.00");
        assertTrue(rates.getRequests().isEmpty());
    }

    @Test
    public void testAsksForEachCurrencyOnce() throws Exception {
        converter.convert("12.50 EUR", PriceFormatter.SYMBOL, duckling);
        converter.convert("€3", PriceFormatter.SYMBOL, duckling);
        converter.convert("12 riyal", PriceFormatter.SYMBOL, duckling);

        assertEquals(rates.getRequests(), List.of("EUR>USD", "SAR>USD"));
        assertEquals(converter.getRates().keySet(), java.util.Set.of("EUR", "SAR"));
    }

    @Test
    public void testCurrencyWithNoRateIsLeftUnchangedAndAskedOnce() throws Exception {
        // The fake has no DZD rate, as Frankfurter answers for a currency it doesn't know
        assertNull(converter.convert("12 dinar", PriceFormatter.SYMBOL, duckling));
        assertNull(converter.convert("12 dinar", PriceFormatter.SYMBOL, duckling));

        assertEquals(rates.getRequests(), List.of("DZD>USD"));
        assertTrue(converter.getRates().isEmpty());
    }

    @Test
    public void testNonPriceIsLeftUnchangedWithoutAskingForRates() throws Exception {
        assertNull(converter.convert("free", PriceFormatter.SYMBOL, duckling));
        assertTrue(rates.getRequests().isEmpty());
    }

    @Test
    public void testRatesApiDownThrowsItsOwnError() {
        rates.setUnreachable(true);

        PriceConverter.RatesUnreachableException e = expectThrows(PriceConverter.RatesUnreachableException.class,
                () -> converter.convert("12.50 EUR", PriceFormatter.SYMBOL, duckling));
        assertEquals(e.getMessage(), "Couldn't reach rates API");
    }

    @Test
    public void testNoRatesClientThrowsTheRatesError() {
        PriceConverter noClient = new PriceConverter("USD", Map.of(), null);

        assertThrows(PriceConverter.RatesUnreachableException.class,
                () -> noClient.convert("12.50 EUR", PriceFormatter.SYMBOL, duckling));
    }

    @Test
    public void testSavedRatesAreUsedInsteadOfFetching() throws Exception {
        PriceConverter saved = new PriceConverter("USD",
                Map.of("EUR", new ExchangeRate(new BigDecimal("2"), "2026-01-02")), rates);

        assertEquals(saved.convert("12.50 EUR", PriceFormatter.SYMBOL, duckling), "$25.00");
        assertTrue(rates.getRequests().isEmpty());
    }

    @Test
    public void testDescribesRateWithItsDate() throws Exception {
        duckling.setPriceResult("1000000 rial", "1000000", "rial");

        converter.convert("12.50 EUR", PriceFormatter.SYMBOL, duckling);
        converter.convert("1000000 rial", PriceFormatter.SYMBOL, duckling);

        assertEquals(converter.describeRate("EUR"), "1 EUR = 1.0866 USD (2026-12-10)");
        assertEquals(converter.describeRate("IRR"), "1 IRR = 0.00000050336 USD (2026-12-09)");
        assertEquals(converter.getCurrencyOf("12.50 EUR"), "EUR");
        assertNull(converter.getCurrencyOf("$12"));
    }
}
