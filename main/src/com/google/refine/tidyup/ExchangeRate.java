
package com.google.refine.tidyup;

import java.math.BigDecimal;

/**
 * One exchange rate from the rates API: one unit of the source currency is worth {@code rate} of the target currency,
 * as published on {@code date} (for example "2026-12-10").
 */
public record ExchangeRate(BigDecimal rate, String date) {
}
