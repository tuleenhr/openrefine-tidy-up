
package com.google.refine.tidyup;

import java.io.IOException;
import java.math.BigDecimal;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Converts price cells to one currency and writes them in the preset the user picked. Each currency's rate is fetched
 * once and then reused, so one Apply or preview uses one rate per currency. Rates saved with an operation are used
 * instead of fetching new ones, so a re-run of a saved operation gives the same result.
 */
public class PriceConverter {

    /** Thrown when the rates API can't be reached, so the user sees a different message than for Duckling. */
    public static class RatesUnreachableException extends IOException {

        public RatesUnreachableException(Throwable cause) {
            super(RatesClients.COULD_NOT_REACH_RATES_API, cause);
        }
    }

    private final String _targetCurrency;
    private final RatesClient _ratesClient;
    // Rates by source currency, in the order they were first used
    private final Map<String, ExchangeRate> _rates = new LinkedHashMap<>();
    private final Set<String> _unknownCurrencies = new HashSet<>();
    // The source currency of each cell text that was converted, so the preview can name the most common one
    private final Map<String, String> _currencyByText = new HashMap<>();

    /**
     * @param targetCurrency
     *            an ISO 4217 code, such as "USD"
     * @param savedRates
     *            rates saved with the operation, by source currency; may be empty
     */
    public PriceConverter(String targetCurrency, Map<String, ExchangeRate> savedRates, RatesClient ratesClient) {
        _targetCurrency = targetCurrency;
        _ratesClient = ratesClient;
        if (savedRates != null) {
            _rates.putAll(savedRates);
        }
    }

    /**
     * Works out what Tidy Up writes into one cell when converting prices.
     *
     * @param value
     *            nonblank text supplied through {@link TidyUpFormatting#formatNonBlank}
     * @param preset
     *            one of {@link PriceFormatter#PRICE_PRESETS}
     * @return the converted price, or null if the cell isn't a price or its currency has no rate (left unchanged)
     * @throws IOException
     *             if Duckling or the rates API can't be reached; for the rates API, a {@link RatesUnreachableException}
     */
    public String convert(String value, String preset, DucklingClient duckling) throws IOException {
        ParsedPrice price = PriceFormatter.parsePrice(value, PriceFormatter.PRICE_LOCALE, duckling);
        if (price == null) {
            return null;
        }
        // A price already in the target currency is only reformatted
        if (price.currency().equals(_targetCurrency)) {
            return PriceFormatter.formatPrice(price.amount(), _targetCurrency, preset);
        }
        ExchangeRate rate = rateFor(price.currency());
        if (rate == null) {
            return null;
        }
        _currencyByText.put(value, price.currency());
        // formatPrice rounds, so the amount is passed unrounded
        BigDecimal converted = price.amount().multiply(rate.rate());
        return PriceFormatter.formatPrice(converted, _targetCurrency, preset);
    }

    // [START] Use the saved or already fetched rate; otherwise fetch it once. A currency the API doesn't know is
    // remembered too, so it isn't asked for again
    private ExchangeRate rateFor(String currency) throws IOException {
        if (_rates.containsKey(currency)) {
            return _rates.get(currency);
        }
        if (_unknownCurrencies.contains(currency)) {
            return null;
        }
        if (_ratesClient == null) {
            throw new RatesUnreachableException(null);
        }
        ExchangeRate rate;
        try {
            rate = _ratesClient.getRate(currency, _targetCurrency);
        } catch (IOException e) {
            throw new RatesUnreachableException(e);
        }
        if (rate == null) {
            _unknownCurrencies.add(currency);
        } else {
            _rates.put(currency, rate);
        }
        return rate;
    }
    // [END]

    public String getTargetCurrency() {
        return _targetCurrency;
    }

    /** The rates used, by source currency: the saved ones and any fetched since. */
    public Map<String, ExchangeRate> getRates() {
        return Collections.unmodifiableMap(_rates);
    }

    /** The source currency of a cell text that was converted, or null if it wasn't. */
    public String getCurrencyOf(String text) {
        return _currencyByText.get(text);
    }

    /** Writes a rate as "1 EUR = 1.0866 USD (2026-12-10)", for the history description and the preview. */
    public String describeRate(String currency) {
        ExchangeRate rate = _rates.get(currency);
        return "1 " + currency + " = " + rate.rate().stripTrailingZeros().toPlainString() + " " + _targetCurrency
                + " (" + rate.date() + ")";
    }
}
