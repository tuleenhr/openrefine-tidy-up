
package com.google.refine.tidyup;

import java.io.IOException;

public interface RatesClient {

    /**
     * Today's rate from one currency to another; on weekends and holidays, the last working day's.
     *
     * @param fromCurrency
     *            an ISO 4217 code, such as "EUR"
     * @param toCurrency
     *            an ISO 4217 code, such as "USD"
     * @return the rate, or null if the rates API doesn't know one of the currencies
     * @throws IOException
     *             if the rates API can't be reached or its reply can't be read
     */
    ExchangeRate getRate(String fromCurrency, String toCurrency) throws IOException;
}
