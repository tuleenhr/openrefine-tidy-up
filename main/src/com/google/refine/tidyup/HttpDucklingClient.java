
package com.google.refine.tidyup;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import org.apache.hc.core5.http.message.BasicNameValuePair;

import com.google.refine.util.HttpClient;
import com.google.refine.util.ParsingUtilities;

/**
 * Calls a Duckling server's {@code POST /parse}, which takes the text and locale as form fields.
 */
public class HttpDucklingClient implements DucklingClient {

    public static final String DEFAULT_PARSE_URL = "http://localhost:8000/parse";

    private final String _parseUrl;
    private final HttpClient _httpClient;

    public HttpDucklingClient() {
        this(DEFAULT_PARSE_URL, new HttpClient());
    }

    HttpDucklingClient(String parseUrl, HttpClient httpClient) {
        _parseUrl = parseUrl;
        _httpClient = httpClient;
    }

    @Override
    public List<DucklingEntity> parse(String text, String locale) throws IOException {
        String reply = _httpClient.postForm(_parseUrl, List.of(
                new BasicNameValuePair("text", text),
                new BasicNameValuePair("locale", locale)));

        // [START] Read each value Duckling found, e.g. {"body": "3/14/2026", "dim": "time", "value": {"value":
        // "2026-03-14T…", "grain": "day"}}. "body" is the part of the text Duckling matched. Prices have a currency
        // instead of a grain: {"dim": "amount-of-money", "value": {"value": 12.5, "unit": "EUR"}}.
        JsonNode results;
        try {
            results = ParsingUtilities.mapper.readTree(reply);
        } catch (JsonProcessingException e) {
            throw new IOException("Duckling's reply could not be read", e);
        }
        if (results == null || !results.isArray()) {
            throw new IOException("Duckling's reply was not a list: " + reply);
        }
        List<DucklingEntity> entities = new ArrayList<>();
        for (JsonNode result : results) {
            JsonNode value = result.path("value");
            entities.add(new DucklingEntity(
                    result.path("dim").asText(null),
                    value.path("value").asText(null),
                    value.path("grain").asText(null),
                    result.path("body").asText(null),
                    value.path("unit").asText(null)));
        }
        return entities;
        // [END]
    }
}
