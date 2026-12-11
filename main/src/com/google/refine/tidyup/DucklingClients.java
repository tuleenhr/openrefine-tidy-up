
package com.google.refine.tidyup;

/**
 * Holds the {@link DucklingClient} that Tidy Up uses, so tests can swap in a fake. A null client is treated the same as
 * Duckling not being reachable.
 */
public class DucklingClients {

    public static final String COULD_NOT_REACH_API = "Couldn't reach API";

    private static DucklingClient ducklingClient = new HttpDucklingClient();

    public static DucklingClient getDucklingClient() {
        return ducklingClient;
    }

    public static void setDucklingClient(DucklingClient client) {
        ducklingClient = client;
    }
}
