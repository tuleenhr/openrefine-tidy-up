
package com.google.refine.tidyup;

/**
 * Holds the rates client that the preview and the operation use, so tests can swap in a fake, as
 * {@link DucklingClients} does for Duckling.
 */
public class RatesClients {

    public static final String COULD_NOT_REACH_RATES_API = "Couldn't reach rates API";

    private static RatesClient ratesClient = new HttpRatesClient();

    public static RatesClient getRatesClient() {
        return ratesClient;
    }

    public static void setRatesClient(RatesClient client) {
        ratesClient = client;
    }
}
