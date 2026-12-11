
package com.google.refine.tidyup;

/**
 * One value that Duckling found in a piece of text, such as a date.
 */
public class DucklingEntity {

    private final String _dim;
    private final String _value;
    private final String _grain;
    private final String _body;
    private final String _unit;

    /**
     * @param grain
     *            for "time" only, how precise the value is, e.g. "day", "month" or "year"; null otherwise
     */
    public DucklingEntity(String dim, String value, String grain) {
        this(dim, value, grain, null);
    }

    /**
     * @param body
     *            the part of the text Duckling matched, e.g. "on Mar 5, 2026" in "Paid on Mar 5, 2026"; null if unknown
     */
    public DucklingEntity(String dim, String value, String grain, String body) {
        this(dim, value, grain, body, null);
    }

    /**
     * @param unit
     *            for "amount-of-money", the currency exactly as Duckling gives it, e.g. "EUR", "$" or "cent"; null
     *            otherwise
     */
    public DucklingEntity(String dim, String value, String grain, String body, String unit) {
        _dim = dim;
        _value = value;
        _grain = grain;
        _body = body;
        _unit = unit;
    }

    public String getDim() {
        return _dim;
    }

    public String getValue() {
        return _value;
    }

    public String getGrain() {
        return _grain;
    }

    public String getBody() {
        return _body;
    }

    public String getUnit() {
        return _unit;
    }
}
