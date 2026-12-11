
package com.google.refine.tidyup;

import java.math.BigDecimal;

/**
 * A temperature read from a cell, with its original numeric value and normalized unit ("C" or "F").
 */
public record ParsedTemperature(BigDecimal value, String unit) {
}
