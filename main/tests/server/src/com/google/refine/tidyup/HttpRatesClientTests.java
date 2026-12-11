
package com.google.refine.tidyup;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertThrows;

import java.io.IOException;
import java.math.BigDecimal;
import java.util.concurrent.TimeUnit;

import mockwebserver3.MockResponse;
import mockwebserver3.MockWebServer;
import mockwebserver3.RecordedRequest;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import com.google.refine.util.HttpClient;

public class HttpRatesClientTests {

    // Real replies from the Frankfurter v2 API on 12/9/2026
    private static final String EUR_TO_USD_REPLY = "[{\"date\":\"2026-12-10\",\"base\":\"EUR\",\"quote\":\"USD\","
            + "\"rate\":1.0866}]";
    private static final String IRR_TO_USD_REPLY = "[{\"date\":\"2026-12-09\",\"base\":\"IRR\",\"quote\":\"USD\","
            + "\"rate\":0.00000050336}]";
    private static final String UNKNOWN_CURRENCY_REPLY = "{\"status\":422,\"message\":\"invalid currency: XYZ\"}";

    private MockWebServer server;
    private HttpRatesClient client;

    @BeforeMethod
    public void setUp() throws IOException {
        server = new MockWebServer();
        server.start();
        // Short retry delay so tests that hit an HTTP error don't wait
        client = new HttpRatesClient(server.url("/v2/rates").toString(), new HttpClient(0, 10));
    }

    @AfterMethod
    public void tearDown() {
        server.close();
    }

    private void reply(int code, String body) {
        server.enqueue(new MockResponse.Builder().code(code).body(body).build());
    }

    @Test
    public void testAsksForOneCurrencyAgainstAnother() throws Exception {
        reply(200, EUR_TO_USD_REPLY);

        client.getRate("EUR", "USD");

        RecordedRequest request = server.takeRequest(5, TimeUnit.SECONDS);
        assertEquals(request.getMethod(), "GET");
        assertEquals(request.getUrl().encodedPath(), "/v2/rates");
        assertEquals(request.getUrl().queryParameter("base"), "EUR");
        assertEquals(request.getUrl().queryParameter("quotes"), "USD");
    }

    @Test
    public void testReadsRateAndDate() throws Exception {
        reply(200, EUR_TO_USD_REPLY);

        ExchangeRate rate = client.getRate("EUR", "USD");

        assertEquals(rate.rate().compareTo(new BigDecimal("1.0866")), 0);
        assertEquals(rate.date(), "2026-12-10");
    }

    @Test
    public void testReadsVerySmallRateExactly() throws Exception {
        reply(200, IRR_TO_USD_REPLY);

        ExchangeRate rate = client.getRate("IRR", "USD");

        assertEquals(rate.rate().compareTo(new BigDecimal("0.00000050336")), 0);
        assertEquals(rate.date(), "2026-12-09");
    }

    @Test
    public void testUnknownCurrencyGivesNull() throws Exception {
        reply(422, UNKNOWN_CURRENCY_REPLY);

        assertNull(client.getRate("XYZ", "USD"));
    }

    @Test
    public void testReplyWithoutTheCurrencyGivesNull() throws Exception {
        reply(200, "[]");

        assertNull(client.getRate("EUR", "USD"));
    }

    @Test
    public void testServerErrorThrows() {
        reply(500, "error");
        reply(500, "error");
        reply(500, "error");
        reply(500, "error");

        assertThrows(IOException.class, () -> client.getRate("EUR", "USD"));
    }

    @Test
    public void testReplyThatIsNotJsonThrows() {
        reply(200, "<html>not json</html>");

        assertThrows(IOException.class, () -> client.getRate("EUR", "USD"));
    }

    @Test
    public void testUnreachableApiThrows() throws IOException {
        server.close();

        assertThrows(IOException.class, () -> client.getRate("EUR", "USD"));
    }
}
