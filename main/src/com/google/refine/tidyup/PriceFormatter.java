
package com.google.refine.tidyup;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Currency;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Reads prices from cells using what Duckling found, and writes them in the preset the user picked. Tidy Up's
 * operation, preview and currency conversion all use this, so they agree on which cells are prices and how they look.
 */
public class PriceFormatter {

    // [START] The presets, named by how they write 1234 US dollars (1234 euros for the European one). The dialog shows
    // these names, as it shows the patterns for dates
    public static final String SYMBOL = "$1234.00";
    public static final String CODE_AFTER = "1234.00 USD";
    public static final String CODE_BEFORE = "USD 1234.00";
    public static final String SYMBOL_THOUSANDS = "$1,234.00";
    public static final String EUROPEAN = "1.234,00 €";

    public static final List<String> PRICE_PRESETS = List.of(SYMBOL, CODE_AFTER, CODE_BEFORE, SYMBOL_THOUSANDS, EUROPEAN);
    // [END]

    // [START] Only these currencies are written with a symbol. Duckling reads each of them back as the same currency,
    // so a second Tidy Up run can't change it; others show their code ("A$" would be read back as US dollars)
    private static final Map<String, String> SYMBOLS = Map.of(
            "USD", "$",
            "EUR", "€",
            "GBP", "£",
            "JPY", "¥");
    // [END]

    // Prices are rounded to 2 decimals, except these currencies, which have none (decided by the group on 12/3)
    private static final Set<String> NO_DECIMALS = Set.of("JPY", "KRW");

    // Which locale prices are read in isn't decided yet; en_US reads "12,500 USD" as 12500
    static final String PRICE_LOCALE = TidyUpOptions.US_LOCALE;

    private static final String MONEY = "amount-of-money";

    // [START] Currencies Duckling can't pin down, assumed to be the most used one (decided by the group on 12/3)
    private static final Map<String, String> ASSUMED_CURRENCIES = Map.of(
            "$", "USD",
            "£", "GBP",
            "riyal", "SAR",
            "dinar", "DZD",
            "rial", "IRR");
    private static final String CENT = "cent";
    // [END]

    /**
     * Reads the price in one cell.
     *
     * @param value
     *            nonblank text supplied through {@link TidyUpFormatting#formatNonBlank}
     * @return the price, or null if the cell should be left unchanged
     * @throws IOException
     *             if Duckling can't be reached
     */
    public static ParsedPrice parsePrice(String value, String locale, DucklingClient client) throws IOException {
        return parsePrice(value, client.parse(value, locale));
    }

    /**
     * @param value
     *            the cell's text that Duckling parsed
     * @param entities
     *            what Duckling found in it
     * @return the price, or null if the cell should be left unchanged
     */
    public static ParsedPrice parsePrice(String value, List<DucklingEntity> entities) {
        // [START] Keep only cells that are exactly one price and nothing else. Duckling leaves out what it isn't sure
        // of, so "-$5" matches only "$5", "$12-15" only "$12" and "Paid $5" only "$5": those stay unchanged
        List<DucklingEntity> prices = entities.stream()
                .filter(entity -> MONEY.equals(entity.getDim()))
                .toList();
        if (prices.size() != 1) {
            return null;
        }
        DucklingEntity price = prices.get(0);
        if (!value.strip().equals(price.getBody())) {
            return null;
        }
        // [END]

        // [START] Read the amount; ranges like "under $20" have none
        if (price.getValue() == null) {
            return null;
        }
        BigDecimal amount;
        try {
            amount = new BigDecimal(price.getValue());
        } catch (NumberFormatException e) {
            return null;
        }
        // [END]

        // [START] Turn Duckling's currency into an ISO code; leave the cell unchanged if we can't
        String unit = price.getUnit();
        if (CENT.equals(unit)) {
            return new ParsedPrice(amount.movePointLeft(2), "USD");
        }
        String currency = ASSUMED_CURRENCIES.getOrDefault(unit, unit);
        if (!isIsoCurrency(currency)) {
            return null;
        }
        return new ParsedPrice(amount, currency);
        // [END]
    }

    public static boolean isPricePreset(String preset) {
        return preset != null && PRICE_PRESETS.contains(preset);
    }

    /**
     * Works out what Tidy Up writes into one cell when reformatting prices. The cell keeps its own currency.
     *
     * @param value
     *            nonblank text supplied through {@link TidyUpFormatting#formatNonBlank}
     * @param preset
     *            one of {@link #PRICE_PRESETS}
     * @return formatted text, even if identical to the input, or null if unsupported or uncertain
     * @throws IOException
     *             if Duckling can't be reached
     */
    public static String tidyUpPrice(String value, String preset, TidyUpOptions options, DucklingClient client)
            throws IOException {
        ParsedPrice price = parsePrice(value, PRICE_LOCALE, client);
        return price == null ? null : formatPrice(price.amount(), price.currency(), preset);
    }

    /**
     * Writes an amount in a currency the way a preset says, e.g. 1234.5 EUR in {@link #SYMBOL_THOUSANDS} is
     * "€1,234.50". Rounds half-up to 2 decimals, or none for JPY and KRW. Currency conversion uses this to write
     * converted amounts (handoff H4).
     *
     * @param currency
     *            an ISO 4217 code, as in {@link ParsedPrice#currency()}
     * @param preset
     *            one of {@link #PRICE_PRESETS}
     * @throws IllegalArgumentException
     *             if the preset isn't one of {@link #PRICE_PRESETS}
     */
    public static String formatPrice(BigDecimal amount, String currency, String preset) {
        // [START] Round, then write the number plainly ("1234.50") or with separators ("1,234.50", "1.234,50")
        int decimals = NO_DECIMALS.contains(currency) ? 0 : 2;
        String plain = amount.setScale(decimals, RoundingMode.HALF_UP).toPlainString();
        String symbol = SYMBOLS.get(currency);
        // A currency with no symbol shows its code and a space: "SAR 1234.00"
        String symbolBefore = symbol != null ? symbol : currency + " ";
        // [END]

        // [START] Put the number and the currency together as the preset says
        switch (preset) {
            case SYMBOL:
                return symbolBefore + plain;
            case CODE_AFTER:
                return plain + " " + currency;
            case CODE_BEFORE:
                return currency + " " + plain;
            case SYMBOL_THOUSANDS:
                return symbolBefore + withSeparators(plain, ',', '.');
            case EUROPEAN:
                return withSeparators(plain, '.', ',') + " " + (symbol != null ? symbol : currency);
            default:
                throw new IllegalArgumentException("Unsupported price format: " + preset);
        }
        // [END]
    }

    /**
     * @param plain
     *            a number such as "1234567.50" or "1234"
     * @return the number with a separator between each group of three digits, e.g. "1,234,567.50"
     */
    private static String withSeparators(String plain, char thousands, char decimal) {
        int point = plain.indexOf('.');
        String whole = point < 0 ? plain : plain.substring(0, point);
        StringBuilder result = new StringBuilder();
        for (int i = 0; i < whole.length(); i++) {
            if (i > 0 && (whole.length() - i) % 3 == 0) {
                result.append(thousands);
            }
            result.append(whole.charAt(i));
        }
        if (point >= 0) {
            result.append(decimal).append(plain.substring(point + 1));
        }
        return result.toString();
    }

    private static boolean isIsoCurrency(String code) {
        if (code == null || !code.matches("[A-Z]{3}")) {
            return false;
        }
        try {
            Currency.getInstance(code);
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
