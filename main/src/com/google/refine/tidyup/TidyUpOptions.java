
package com.google.refine.tidyup;

import javax.servlet.http.HttpServletRequest;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonInclude.Include;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * The choices the user made in the Tidy Up dialog besides the format: whether dates are day-first, and which currency
 * or unit to convert to. Detect, preview and apply all read these, and the operation stores them in history.
 */
public class TidyUpOptions {

    public static final String US_LOCALE = "en_US";
    public static final String DAY_FIRST_LOCALE = "en_GB";

    /** US dates (month first) and no conversion: used when the dialog sends no options, and for older history. */
    public static final TidyUpOptions DEFAULT = new TidyUpOptions(false, null, null);

    private final boolean _dayFirst;
    private final String _targetCurrency;
    private final String _targetUnit;

    @JsonCreator
    public TidyUpOptions(
            @JsonProperty("dayFirst") boolean dayFirst,
            @JsonProperty("targetCurrency") String targetCurrency,
            @JsonProperty("targetUnit") String targetUnit) {
        _dayFirst = dayFirst;
        _targetCurrency = targetCurrency;
        _targetUnit = targetUnit;
    }

    // [START] Read the dialog's choices from the request; a missing value means US dates and no conversion
    public static TidyUpOptions fromRequest(HttpServletRequest request) {
        return new TidyUpOptions(
                Boolean.parseBoolean(request.getParameter("dayFirst")),
                emptyToNull(request.getParameter("targetCurrency")),
                emptyToNull(request.getParameter("targetUnit")));
    }

    private static String emptyToNull(String value) {
        return value == null || value.isEmpty() ? null : value;
    }
    // [END]

    @JsonProperty("dayFirst")
    public boolean isDayFirst() {
        return _dayFirst;
    }

    @JsonProperty("targetCurrency")
    @JsonInclude(Include.NON_NULL)
    public String getTargetCurrency() {
        return _targetCurrency;
    }

    @JsonProperty("targetUnit")
    @JsonInclude(Include.NON_NULL)
    public String getTargetUnit() {
        return _targetUnit;
    }

    /**
     * @return the Duckling locale that reads dates the way the user chose: day first or month first
     */
    public String locale() {
        return _dayFirst ? DAY_FIRST_LOCALE : US_LOCALE;
    }
}
