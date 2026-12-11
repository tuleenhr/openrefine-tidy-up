
package com.google.refine.tidyup;

import static org.mockito.Mockito.when;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

import java.io.IOException;
import java.io.Serializable;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import com.google.refine.commands.CommandTestBase;
import com.google.refine.expr.MetaParser;
import com.google.refine.grel.Parser;
import com.google.refine.model.Cell;
import com.google.refine.model.Project;
import com.google.refine.util.ParsingUtilities;
import com.google.refine.util.TestUtils;

public class TidyUpPreviewCommandTests extends CommandTestBase {

    private TidyUpPreviewCommand previewCommand;
    private Project project;
    private FakeDucklingClient fakeClient;
    private DucklingClient originalClient;
    private FakeRatesClient fakeRates;
    private RatesClient originalRates;

    @BeforeMethod
    public void setUp() {
        MetaParser.registerLanguageParser("grel", "GREL", Parser.grelParser, "value");

        originalClient = DucklingClients.getDucklingClient();
        fakeClient = TidyUpTestSupport.createDateClient();
        DucklingClients.setDucklingClient(fakeClient);
        originalRates = RatesClients.getRatesClient();
        fakeRates = new FakeRatesClient();
        RatesClients.setRatesClient(fakeRates);

        previewCommand = new TidyUpPreviewCommand();
        project = createProject(new String[] { "date", "keep" },
                new Serializable[][] {
                        { "3/14/2026", "yes" },
                        { "March 15, 2026", "no" },
                        { "n/a", "yes" },
                        { "", "yes" },
                        { "3/14/2026", "yes" },
                        { "3/14/2026", "yes" },
                        { "3/14/2026", "yes" },
                        { "3/14/2026", "yes" },
                        { "3/14/2026", "yes" },
                        { "3/14/2026", "yes" },
                        { "last row", "yes" }
                });

        when(request.getParameter("project")).thenReturn(Long.toString(project.id));
        when(request.getParameter("columnName")).thenReturn("date");
        when(request.getParameter("type")).thenReturn("date");
        when(request.getParameter("format")).thenReturn("yyyy-MM-dd");
        when(request.getParameter("engine")).thenReturn(TidyUpTestSupport.ALL_ROWS_JSON);
    }

    @AfterMethod
    public void tearDown() {
        DucklingClients.setDucklingClient(originalClient);
        RatesClients.setRatesClient(originalRates);
        MetaParser.unregisterLanguageParser("grel");
    }

    private JsonNode previews() throws IOException {
        return ParsingUtilities.mapper.readTree(writer.toString()).get("previews");
    }

    @Test
    public void testShowsPricesInTheChosenPreset() throws Exception {
        // Real Duckling (en_US) replies
        fakeClient.setPriceResult("$12", "12", "$");
        fakeClient.setPriceResult("12.50 EUR", "12.5", "EUR");
        Project prices = createProject(new String[] { "price" },
                new Serializable[][] { { "$12" }, { "12.50 EUR" }, { "free" } });
        when(request.getParameter("project")).thenReturn(Long.toString(prices.id));
        when(request.getParameter("columnName")).thenReturn("price");
        when(request.getParameter("type")).thenReturn("price");
        when(request.getParameter("format")).thenReturn("USD 1234.00");

        previewCommand.doGet(request, response);

        JsonNode previews = previews();
        assertEquals(previews.size(), 3);
        TestUtils.assertEqualsAsJson(previews.get(0).toString(), "{\"row\":1,\"before\":\"$12\",\"after\":\"USD 12.00\"}");
        TestUtils.assertEqualsAsJson(previews.get(1).toString(),
                "{\"row\":2,\"before\":\"12.50 EUR\",\"after\":\"EUR 12.50\"}");
        TestUtils.assertEqualsAsJson(previews.get(2).toString(), "{\"row\":3,\"before\":\"free\",\"after\":\"free\"}");
    }

    // [START] Tidy Up – Tuleen: currency conversion in the preview
    private void usePriceProject() {
        // Real Duckling (en_US) replies
        fakeClient.setPriceResult("$12", "12", "$");
        fakeClient.setPriceResult("12.50 EUR", "12.5", "EUR");
        fakeClient.setPriceResult("€3", "3", "EUR");
        fakeClient.setPriceResult("12 riyal", "12", "riyal");
        Project prices = createProject(new String[] { "price" },
                new Serializable[][] { { "12 riyal" }, { "12.50 EUR" }, { "€3" }, { "$12" }, { "free" } });
        when(request.getParameter("project")).thenReturn(Long.toString(prices.id));
        when(request.getParameter("columnName")).thenReturn("price");
        when(request.getParameter("type")).thenReturn("price");
        when(request.getParameter("format")).thenReturn("$1,234.00");
        when(request.getParameter("targetCurrency")).thenReturn("USD");
    }

    @Test
    public void testConvertsPricesAndShowsTheMostCommonCurrencysRate() throws Exception {
        usePriceProject();

        previewCommand.doGet(request, response);

        JsonNode result = ParsingUtilities.mapper.readTree(writer.toString());
        JsonNode previews = result.get("previews");
        assertEquals(previews.get(0).get("after").asText(), "$3.20");
        assertEquals(previews.get(1).get("after").asText(), "$13.58");
        assertEquals(previews.get(2).get("after").asText(), "$3.26");
        assertEquals(previews.get(3).get("after").asText(), "$12.00");
        assertEquals(previews.get(4).get("after").asText(), "free");
        // Two rows are in euros and one in riyals
        assertEquals(result.get("rate").asText(), "1 EUR = 1.0866 USD (2026-12-10)");
    }

    @Test
    public void testNoRateLineWithoutConversion() throws Exception {
        usePriceProject();
        when(request.getParameter("targetCurrency")).thenReturn(null);

        previewCommand.doGet(request, response);

        assertFalse(ParsingUtilities.mapper.readTree(writer.toString()).has("rate"));
        assertTrue(fakeRates.getRequests().isEmpty());
    }

    @Test
    public void testRatesApiDownGivesItsOwnError() throws Exception {
        usePriceProject();
        fakeRates.setUnreachable(true);

        previewCommand.doGet(request, response);

        TestUtils.assertEqualsAsJson(writer.toString(), "{\"error\":\"Couldn't reach rates API\"}");
    }
    // [END]

    @Test
    public void testShowsBeforeAndAfterForTheFirstTenRows() throws Exception {
        previewCommand.doGet(request, response);

        JsonNode previews = previews();
        assertEquals(previews.size(), 10);
        TestUtils.assertEqualsAsJson(previews.get(0).toString(), "{\"row\":1,\"before\":\"3/14/2026\",\"after\":\"2026-03-14\"}");
        TestUtils.assertEqualsAsJson(previews.get(1).toString(), "{\"row\":2,\"before\":\"March 15, 2026\",\"after\":\"2026-03-15\"}");
    }

    @Test
    public void testRowsThatWouldNotChangeShowTheSameValueTwice() throws Exception {
        previewCommand.doGet(request, response);

        JsonNode previews = previews();
        TestUtils.assertEqualsAsJson(previews.get(2).toString(), "{\"row\":3,\"before\":\"n/a\",\"after\":\"n/a\"}");
        TestUtils.assertEqualsAsJson(previews.get(3).toString(), "{\"row\":4,\"before\":\"\",\"after\":\"\"}");
    }

    @Test
    public void testPreviewPreservesBlanksNonTextAndAlreadyFormattedValues() throws Exception {
        project.rows.get(0).setCell(0, new Cell(" \t ", null));
        project.rows.get(1).setCell(0, new Cell("2026-03-16", null));
        project.rows.get(2).setCell(0, new Cell(42, null));
        project.rows.get(0).flagged = true;
        project.rows.get(1).flagged = true;

        // [START] Preview uses the common input policy and remains read-only for successful no-ops
        previewCommand.doGet(request, response);

        JsonNode previews = previews();
        TestUtils.assertEqualsAsJson(previews.get(0).toString(), "{\"row\":1,\"before\":\" \\t \",\"after\":\" \\t \"}");
        TestUtils.assertEqualsAsJson(previews.get(1).toString(), "{\"row\":2,\"before\":\"2026-03-16\",\"after\":\"2026-03-16\"}");
        TestUtils.assertEqualsAsJson(previews.get(2).toString(), "{\"row\":3,\"before\":\"42\",\"after\":\"42\"}");
        assertEquals(project.rows.get(0).getCellValue(0), " \t ");
        assertEquals(project.rows.get(1).getCellValue(0), "2026-03-16");
        assertEquals(project.rows.get(2).getCellValue(0), 42);
        assertTrue(project.rows.get(0).flagged);
        assertTrue(project.rows.get(1).flagged);
        assertTrue(project.history.getLastPastEntries(1).isEmpty());
        assertTrue(fakeClient.getRequests().stream().noneMatch(request -> request.text().isBlank()));
        // [END]
    }

    @Test
    public void testOnlyShowsRowsInTheCurrentFilter() throws Exception {
        when(request.getParameter("engine")).thenReturn(TidyUpTestSupport.KEEP_ROWS_JSON);

        previewCommand.doGet(request, response);

        JsonNode previews = previews();
        assertEquals(previews.size(), 10);
        assertEquals(previews.get(1).get("before").asText(), "n/a");
        assertEquals(previews.get(9).get("before").asText(), "last row");
    }

    @Test
    public void testRowNumbersAreTheDataTableRowNumbersEvenWhenFiltered() throws Exception {
        when(request.getParameter("engine")).thenReturn(TidyUpTestSupport.KEEP_ROWS_JSON);

        previewCommand.doGet(request, response);

        JsonNode previews = previews();
        // "March 15, 2026" is row 2 and is filtered out, so the second preview row is the data table's row 3
        assertEquals(previews.get(0).get("row").asInt(), 1);
        assertEquals(previews.get(1).get("row").asInt(), 3);
        assertEquals(previews.get(9).get("row").asInt(), 11);
    }

    @Test
    public void testAsksDucklingOnceForEachDistinctValue() throws Exception {
        previewCommand.doGet(request, response);

        // The first ten rows hold three distinct non-blank values: "3/14/2026" (seven times), "March 15, 2026", "n/a"
        assertEquals(fakeClient.getRequests().size(), 3);
        JsonNode previews = previews();
        assertEquals(previews.size(), 10);
        assertEquals(previews.get(9).get("after").asText(), "2026-03-14");
    }

    @Test
    public void testDucklingFailingGivesErrorAndChangesNothing() throws Exception {
        fakeClient.setFailure(new IOException("Connection refused"));

        previewCommand.doGet(request, response);

        TestUtils.assertEqualsAsJson(writer.toString(), "{\"error\":\"Couldn't reach API\"}");
        assertEquals(project.rows.get(0).getCellValue(0), "3/14/2026");
    }

    @Test
    public void testNoClientGivesError() throws Exception {
        DucklingClients.setDucklingClient(null);

        previewCommand.doGet(request, response);

        TestUtils.assertEqualsAsJson(writer.toString(), "{\"error\":\"Couldn't reach API\"}");
    }

    @Test
    public void testDoesNotChangeTheProject() throws Exception {
        previewCommand.doGet(request, response);

        assertEquals(project.rows.get(0).getCellValue(0), "3/14/2026");
        assertTrue(project.history.getLastPastEntries(1).isEmpty());
    }

    @Test
    public void testPreviewReadsDatesDayFirstWhenTheUserChoseIt() throws Exception {
        project.rows.get(0).setCell(0, new Cell("03/05/2026", null));
        fakeClient.setResult("03/05/2026", TidyUpFormatterTests.DAY_FIRST_MAY_3_REPLY);
        when(request.getParameter("dayFirst")).thenReturn("true");

        // [START] The preview asks Duckling in en_GB and shows the date read day first
        previewCommand.doGet(request, response);

        TestUtils.assertEqualsAsJson(previews().get(0).toString(), "{\"row\":1,\"before\":\"03/05/2026\",\"after\":\"2026-05-03\"}");
        assertFalse(fakeClient.getRequests().isEmpty());
        assertTrue(fakeClient.getRequests().stream().allMatch(sent -> "en_GB".equals(sent.locale())));
        // [END]
    }

    @Test
    public void testTemperaturePreviewConvertsOncePerDistinctValueWithoutChangingCellsOrFlags() throws Exception {
        TidyUpTestSupport.addTemperatureResults(fakeClient);
        Project temperatures = createProject(new String[] { "temperature" },
                new Serializable[][] { { "72°F" }, { "22 C" }, { "hot" }, { "" }, { "72°F" }, { "22.2°C" }, { null }, { 42 } });
        temperatures.rows.get(0).flagged = true;
        when(request.getParameter("project")).thenReturn(Long.toString(temperatures.id));
        when(request.getParameter("columnName")).thenReturn("temperature");
        when(request.getParameter("type")).thenReturn("temperature");
        when(request.getParameter("format")).thenReturn("22.2°C");
        when(request.getParameter("targetUnit")).thenReturn("C");
        when(request.getParameter("dayFirst")).thenReturn("true");

        // [START] Temperature preview uses the same conversion options and shared input policy as Apply
        previewCommand.doGet(request, response);

        JsonNode result = previews();
        assertTrue(result != null, writer.toString());
        TestUtils.assertEqualsAsJson(result.toString(), "["
                + "{\"row\":1,\"before\":\"72°F\",\"after\":\"22.2°C\"},"
                + "{\"row\":2,\"before\":\"22 C\",\"after\":\"22.0°C\"},"
                + "{\"row\":3,\"before\":\"hot\",\"after\":\"hot\"},"
                + "{\"row\":4,\"before\":\"\",\"after\":\"\"},"
                + "{\"row\":5,\"before\":\"72°F\",\"after\":\"22.2°C\"},"
                + "{\"row\":6,\"before\":\"22.2°C\",\"after\":\"22.2°C\"},"
                + "{\"row\":7,\"before\":\"\",\"after\":\"\"},"
                + "{\"row\":8,\"before\":\"42\",\"after\":\"42\"}]");
        assertEquals(fakeClient.getRequests(), List.of(
                new FakeDucklingClient.Request("72°F", "en_US"),
                new FakeDucklingClient.Request("22 C", "en_US"),
                new FakeDucklingClient.Request("hot", "en_US"),
                new FakeDucklingClient.Request("22.2°C", "en_US")));
        assertEquals(temperatures.rows.get(0).getCellValue(0), "72°F");
        assertTrue(temperatures.rows.get(0).flagged);
        assertTrue(temperatures.history.getLastPastEntries(1).isEmpty());
        // [END]
    }

    @Test
    public void testTemperaturePreviewRejectsInvalidTargetBeforeCallingDuckling() throws Exception {
        when(request.getParameter("type")).thenReturn("temperature");
        when(request.getParameter("format")).thenReturn("22.2 °C");
        when(request.getParameter("targetUnit")).thenReturn("K");

        previewCommand.doGet(request, response);

        assertErrorNotCSRF();
        assertTrue(fakeClient.getRequests().isEmpty());
    }

    @Test
    public void testUnsupportedFormatGivesError() throws Exception {
        when(request.getParameter("format")).thenReturn("yyyy/dd/MM");

        previewCommand.doGet(request, response);

        assertErrorNotCSRF();
    }

    @Test
    public void testUnknownColumnGivesError() throws Exception {
        when(request.getParameter("columnName")).thenReturn("missing");

        previewCommand.doGet(request, response);

        assertErrorNotCSRF();
    }
}
