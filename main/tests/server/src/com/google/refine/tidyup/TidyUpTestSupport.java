
package com.google.refine.tidyup;

final class TidyUpTestSupport {

    // [START] Share engine JSON for all rows and for rows whose "keep" column is "yes"
    static final String ALL_ROWS_JSON = "{\"mode\":\"row-based\",\"facets\":[]}";

    static final String KEEP_ROWS_JSON = "{\"mode\":\"row-based\",\"facets\":[{"
            + "\"type\":\"list\",\"name\":\"keep\",\"columnName\":\"keep\",\"expression\":\"value\","
            + "\"omitBlank\":false,\"omitError\":false,\"selection\":[{\"v\":{\"v\":\"yes\",\"l\":\"yes\"}}],"
            + "\"selectBlank\":false,\"selectError\":false,\"invert\":false}]}";
    // [END]

    private TidyUpTestSupport() {
    }

    // [START] Give each test a fresh fake with date results shaped like Duckling's real replies
    static FakeDucklingClient createDateClient() {
        FakeDucklingClient client = new FakeDucklingClient();
        client.setDateResult("3/14/2026", "2026-03-14T00:00:00.000-07:00");
        client.setDateResult("March 15, 2026", "2026-03-15T00:00:00.000-07:00");
        client.setDateResult("2026-03-16", "2026-03-16T00:00:00.000-07:00");
        return client;
    }
    // [END]

    // [START] Real Duckling replies for temperature routing; the first six also match in en_GB
    static void addTemperatureResults(FakeDucklingClient client) {
        client.setResult("72°F", new DucklingEntity("temperature", "72", null, "72°F", "fahrenheit"));
        client.setResult("22 C", new DucklingEntity("temperature", "22", null, "22 C", "celsius"),
                new DucklingEntity("amount-of-money", "22", null, "22 C", "cent"));
        client.setResult("22.2°C", new DucklingEntity("temperature", "22.2", null, "22.2°C", "celsius"));
        client.setResult("hot");
        client.setResult("72 degrees", new DucklingEntity("temperature", "72", null, "72 degrees", "degree"));
        client.setResult("20-25°C", new DucklingEntity("temperature", null, null, "20-25°C", null));
    }
    // [END]
}
