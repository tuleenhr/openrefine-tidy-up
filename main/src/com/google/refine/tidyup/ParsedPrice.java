
package com.google.refine.tidyup;

import java.math.BigDecimal;

/**
 * A price Tidy Up read from a cell, e.g. "$12" is 12 USD and "50 cents" is 0.50 USD.
 *
 * @param amount
 *            the exact amount, never negative
 * @param currency
 *            the ISO 4217 code, e.g. "USD", "EUR" or "SAR"
 */
public record ParsedPrice(BigDecimal amount, String currency) {
}
