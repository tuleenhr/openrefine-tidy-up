
package com.google.refine.tidyup;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import org.apache.hc.core5.http.ClassicHttpResponse;
import org.apache.hc.core5.http.ParseException;
import org.apache.hc.core5.http.io.HttpClientResponseHandler;
import org.apache.hc.core5.http.io.entity.EntityUtils;

import com.google.refine.util.HttpClient;
import com.google.refine.util.ParsingUtilities;

/**
 * Gets exchange rates from the Frankfurter v2 API (free, no key), through OpenRefine's {@link HttpClient}.
 */
public class HttpRatesClient implements RatesClient {

    public static final String DEFAULT_RATES_URL = "https://api.frankfurter.dev/v2/rates";

    // Frankfurter answers 422 {"status":422,"message":"invalid currency: XYZ"} for a currency it doesn't know
    private static final int UNKNOWN_CURRENCY = 422;

    private final String _ratesUrl;
    private final HttpClient _httpClient;

    public HttpRatesClient() {
        this(DEFAULT_RATES_URL, new HttpClient());
    }

    HttpRatesClient(String ratesUrl, HttpClient httpClient) {
        _ratesUrl = ratesUrl;
        _httpClient = httpClient;
    }

    @Override
    public ExchangeRate getRate(String fromCurrency, String toCurrency) throws IOException {
        String url = _ratesUrl + "?base=" + URLEncoder.encode(fromCurrency, StandardCharsets.UTF_8)
                + "&quotes=" + URLEncoder.encode(toCurrency, StandardCharsets.UTF_8);

        // [START] Read the reply's text; an unknown currency gives null, any other error means the API can't be used
        HttpClientResponseHandler<String> handler = (ClassicHttpResponse response) -> {
            int status = response.getCode();
            if (status == UNKNOWN_CURRENCY) {
                return null;
            }
            if (status < 200 || status >= 300 || response.getEntity() == null) {
                throw new IOException("The rates API answered with HTTP " + status);
            }
            try {
                return EntityUtils.toString(response.getEntity());
            } catch (ParseException e) {
                throw new IOException("The rates API's reply could not be read", e);
            }
        };
        String reply = _httpClient.getResponse(url, null, handler);
        if (reply == null) {
            return null;
        }
        // [END]

        // [START] Read the rate, e.g. [{"date":"2026-12-10","base":"EUR","quote":"USD","rate":1.0866}]
        JsonNode rows;
        try {
            rows = ParsingUtilities.mapper.readTree(reply);
        } catch (JsonProcessingException e) {
            throw new IOException("The rates API's reply could not be read", e);
        }
        if (rows == null || !rows.isArray()) {
            throw new IOException("The rates API's reply was not a list: " + reply);
        }
        for (JsonNode row : rows) {
            if (toCurrency.equals(row.path("quote").asText(null)) && row.path("rate").isNumber()) {
                return new ExchangeRate(new BigDecimal(row.path("rate").asText()), row.path("date").asText(null));
            }
        }
        return null;
        // [END]
    }
}
