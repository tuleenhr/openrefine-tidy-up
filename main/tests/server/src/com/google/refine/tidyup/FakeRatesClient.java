
package com.google.refine.tidyup;

import java.io.IOException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A rates client for tests. The rates below are copied from the real Frankfurter v2 API on 12/9/2026, e.g. GET
 * /v2/rates?base=EUR&quotes=USD → [{"date":"2026-12-10","base":"EUR","quote":"USD","rate":1.0866}]. A currency
 * Frankfurter doesn't know (it answers 422 "invalid currency") gives null.
 */
public class FakeRatesClient implements RatesClient {

    private final Map<String, ExchangeRate> _rates = new HashMap<>();
    private final List<String> _requests = new ArrayList<>();
    private boolean _unreachable;

    public FakeRatesClient() {
        setRate("EUR", "USD", "1.0866", "2026-12-10");
        setRate("GBP", "USD", "1.3028", "2026-12-10");
        setRate("SAR", "USD", "0.26667", "2026-12-10");
        setRate("JPY", "USD", "0.006213", "2026-12-10");
        setRate("IRR", "USD", "0.00000050336", "2026-12-09");
        setRate("USD", "EUR", "0.92031", "2026-12-10");
    }

    public void setRate(String from, String to, String rate, String date) {
        _rates.put(from + ">" + to, new ExchangeRate(new BigDecimal(rate), date));
    }

    /** Makes every request fail, as when the rates API is down. */
    public void setUnreachable(boolean unreachable) {
        _unreachable = unreachable;
    }

    /** Each request made, as "EUR>USD". */
    public List<String> getRequests() {
        return _requests;
    }

    @Override
    public ExchangeRate getRate(String fromCurrency, String toCurrency) throws IOException {
        _requests.add(fromCurrency + ">" + toCurrency);
        if (_unreachable) {
            throw new IOException("Couldn't reach rates API");
        }
        return _rates.get(fromCurrency + ">" + toCurrency);
    }
}
