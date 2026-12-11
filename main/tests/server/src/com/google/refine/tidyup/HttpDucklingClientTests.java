
package com.google.refine.tidyup;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertThrows;
import static org.testng.Assert.assertTrue;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.TimeUnit;

import mockwebserver3.MockResponse;
import mockwebserver3.MockWebServer;
import mockwebserver3.RecordedRequest;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import com.google.refine.util.HttpClient;

public class HttpDucklingClientTests {

    // A real reply from Duckling (rasa/duckling) for "3/14/2026" with locale en_US
    private static final String DATE_REPLY = "[{\"body\":\"3/14/2026\",\"start\":0,\"value\":{\"values\":[{\"value\":"
            + "\"2026-03-14T00:00:00.000-07:00\",\"grain\":\"day\",\"type\":\"value\"}],\"value\":"
            + "\"2026-03-14T00:00:00.000-07:00\",\"grain\":\"day\",\"type\":\"value\"},\"end\":9,\"dim\":\"time\","
            + "\"latent\":false}]";

    // A real reply from Duckling for "Paid on Mar 5, 2026" with locale en_US: body covers only part of the text
    private static final String DATE_IN_TEXT_REPLY = "[{\"body\":\"on Mar 5, 2026\",\"start\":5,\"value\":{\"values\":"
            + "[{\"value\":\"2026-03-05T00:00:00.000-08:00\",\"grain\":\"day\",\"type\":\"value\"}],\"value\":"
            + "\"2026-03-05T00:00:00.000-08:00\",\"grain\":\"day\",\"type\":\"value\"},\"end\":19,\"dim\":\"time\","
            + "\"latent\":false}]";

    // A real reply from Duckling for "12.50 EUR" with locale en_US
    private static final String PRICE_REPLY = "[{\"body\":\"12.50 EUR\",\"start\":0,\"value\":{\"value\":12.5,"
            + "\"type\":\"value\",\"unit\":\"EUR\"},\"end\":9,\"dim\":\"amount-of-money\",\"latent\":false}]";

    private MockWebServer server;
    private HttpDucklingClient client;

    @BeforeMethod
    public void setUp() throws IOException {
        server = new MockWebServer();
        server.start();
        // Short retry delay so tests that hit an HTTP error don't wait
        client = new HttpDucklingClient(server.url("/parse").toString(), new HttpClient(0, 10));
    }

    @AfterMethod
    public void tearDown() {
        server.close();
    }

    private void reply(int code, String body) {
        server.enqueue(new MockResponse.Builder().code(code).body(body).build());
    }

    @Test
    public void sendsTextAndLocaleAsFormFields() throws Exception {
        reply(200, "[]");

        client.parse("3/14/2026", "en_US");

        RecordedRequest request = server.takeRequest(5, TimeUnit.SECONDS);
        assertEquals(request.getMethod(), "POST");
        assertEquals(request.getUrl().encodedPath(), "/parse");
        assertTrue(request.getHeaders().get("Content-Type").startsWith("application/x-www-form-urlencoded"));
        assertEquals(request.getBody().utf8(), "text=3%2F14%2F2026&locale=en_US");
    }

    @Test
    public void sendsNonAsciiTextAsUtf8() throws Exception {
        reply(200, "[]");

        client.parse("14 März 2026", "de_DE");

        RecordedRequest request = server.takeRequest(5, TimeUnit.SECONDS);
        assertEquals(request.getBody().utf8(), "text=14+M%C3%A4rz+2026&locale=de_DE");
    }

    @Test
    public void readsDateFromDucklingReply() throws Exception {
        reply(200, DATE_REPLY);

        List<DucklingEntity> entities = client.parse("3/14/2026", "en_US");

        assertEquals(entities.size(), 1);
        assertEquals(entities.get(0).getDim(), "time");
        assertEquals(entities.get(0).getValue(), "2026-03-14T00:00:00.000-07:00");
        assertEquals(entities.get(0).getGrain(), "day");
        assertEquals(entities.get(0).getBody(), "3/14/2026");
    }

    @Test
    public void readsMatchedTextWhenDateIsInsideOtherText() throws Exception {
        reply(200, DATE_IN_TEXT_REPLY);

        List<DucklingEntity> entities = client.parse("Paid on Mar 5, 2026", "en_US");

        assertEquals(entities.size(), 1);
        assertEquals(entities.get(0).getBody(), "on Mar 5, 2026");
    }

    @Test
    public void readsAmountAndCurrencyFromPriceReply() throws Exception {
        reply(200, PRICE_REPLY);

        List<DucklingEntity> entities = client.parse("12.50 EUR", "en_US");

        assertEquals(entities.size(), 1);
        assertEquals(entities.get(0).getDim(), "amount-of-money");
        assertEquals(entities.get(0).getValue(), "12.5");
        assertEquals(entities.get(0).getUnit(), "EUR");
        assertEquals(entities.get(0).getBody(), "12.50 EUR");
        assertNull(entities.get(0).getGrain());
    }

    @Test
    public void readsEveryValueAndLeavesGrainAndBodyNullWhenMissing() throws Exception {
        reply(200, "[{\"dim\":\"amount-of-money\",\"value\":{\"value\":12,\"type\":\"value\",\"unit\":\"USD\"}},"
                + "{\"dim\":\"time\",\"value\":{\"value\":\"2026-03-01T00:00:00.000-08:00\",\"grain\":\"month\"}}]");

        List<DucklingEntity> entities = client.parse("$12 in March 2026", "en_US");

        assertEquals(entities.size(), 2);
        assertEquals(entities.get(0).getDim(), "amount-of-money");
        assertEquals(entities.get(0).getValue(), "12");
        assertNull(entities.get(0).getGrain());
        assertNull(entities.get(0).getBody());
        assertEquals(entities.get(1).getGrain(), "month");
        assertNull(entities.get(1).getUnit());
    }

    @Test
    public void returnsEmptyListWhenNothingFound() throws Exception {
        reply(200, "[]");

        assertTrue(client.parse("n/a", "en_US").isEmpty());
    }

    @Test
    public void throwsWhenDucklingRepliesWithHttpError() {
        reply(422, "Need a 'text' parameter to parse");

        assertThrows(IOException.class, () -> client.parse("3/14/2026", "en_US"));
    }

    @Test
    public void throwsWhenReplyIsNotJson() {
        reply(200, "<html>not duckling</html>");

        assertThrows(IOException.class, () -> client.parse("3/14/2026", "en_US"));
    }

    @Test
    public void throwsWhenReplyIsNotAList() {
        reply(200, "{\"error\":\"oops\"}");

        assertThrows(IOException.class, () -> client.parse("3/14/2026", "en_US"));
    }

    @Test
    public void throwsWhenDucklingCannotBeReached() {
        server.close();

        assertThrows(IOException.class, () -> client.parse("3/14/2026", "en_US"));
    }
}
