
package com.google.refine.tidyup;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A stand-in for Duckling in tests. It returns the results it was given for each text, records every request, and can
 * be told to fail as if Duckling couldn't be reached.
 */
public class FakeDucklingClient implements DucklingClient {

    public record Request(String text, String locale) {
    }

    private final Map<String, List<DucklingEntity>> _results = new HashMap<>();
    private final List<Request> _requests = new ArrayList<>();
    private IOException _failure;

    /**
     * Sets what {@link #parse} returns for this text. Texts with no results set return an empty list.
     */
    public void setResult(String text, DucklingEntity... entities) {
        _results.put(text, List.of(entities));
    }

    /**
     * Sets a result of a full date (grain "day") that matches the whole text, as real Duckling returns for a date on
     * its own. Like real Duckling, the matched text (body) leaves out surrounding spaces. For a date inside other text,
     * use {@link #setResult} with the body from Duckling's real reply.
     */
    public void setDateResult(String text, String isoValue) {
        setResult(text, new DucklingEntity("time", isoValue, "day", text.strip()));
    }

    /**
     * Sets a result of one price that matches the whole text, as real Duckling returns for a price on its own, e.g.
     * ("$12", "12", "$") or ("12.50 EUR", "12.5", "EUR"). Copy the amount and unit from Duckling's real reply.
     */
    public void setPriceResult(String text, String amount, String unit) {
        setResult(text, new DucklingEntity("amount-of-money", amount, null, text.strip(), unit));
    }

    /**
     * Makes every later call to {@link #parse} throw this exception. Pass null to stop failing.
     */
    public void setFailure(IOException failure) {
        _failure = failure;
    }

    public List<Request> getRequests() {
        return _requests;
    }

    @Override
    public List<DucklingEntity> parse(String text, String locale) throws IOException {
        _requests.add(new Request(text, locale));
        if (_failure != null) {
            throw _failure;
        }
        return _results.getOrDefault(text, List.of());
    }
}
