
package com.google.refine.tidyup;

import static org.mockito.Mockito.when;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertTrue;

import java.io.IOException;
import java.io.Serializable;

import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import com.google.refine.commands.CommandTestBase;
import com.google.refine.expr.MetaParser;
import com.google.refine.grel.Parser;
import com.google.refine.model.Project;
import com.google.refine.util.TestUtils;

public class TidyUpDetectCommandTests extends CommandTestBase {

    private static final String DATE_REPLY = "{\"type\":\"date\","
            + "\"presets\":[\"yyyy-MM-dd\",\"MM/dd/yyyy\",\"dd/MM/yyyy\",\"MMMM d, yyyy\",\"dd-MM-yyyy\",\"dd.MM.yyyy\"]}";
    private static final String UNSUPPORTED_REPLY = "{\"type\":\"unsupported\"}";
    private static final String ERROR_REPLY = "{\"type\":\"error\",\"message\":\"Couldn't reach API\"}";

    private TidyUpDetectCommand detectCommand;
    private Project project;
    private FakeDucklingClient fakeClient;
    private DucklingClient originalClient;

    @BeforeMethod
    public void setUp() {
        MetaParser.registerLanguageParser("grel", "GREL", Parser.grelParser, "value");

        originalClient = DucklingClients.getDucklingClient();
        fakeClient = TidyUpTestSupport.createDateClient();
        DucklingClients.setDucklingClient(fakeClient);

        detectCommand = new TidyUpDetectCommand();
        // "date" holds only dates; "name" holds no dates; "mixed" holds dates only in the rows marked "keep"
        project = createProject(new String[] { "date", "name", "mixed", "blank", "keep" },
                new Serializable[][] {
                        { "3/14/2026", "Alice", "3/14/2026", "", "yes" },
                        { "March 15, 2026", "Bob", "March 15, 2026", "", "yes" },
                        { "3/14/2026", "Carol", "Carol", "", "no" },
                        { "March 15, 2026", "Dan", "Dan", "", "no" },
                        { "3/14/2026", "Eve", "Eve", "", "no" }
                });

        when(request.getParameter("project")).thenReturn(Long.toString(project.id));
        when(request.getParameter("columnName")).thenReturn("date");
        when(request.getParameter("engine")).thenReturn(TidyUpTestSupport.ALL_ROWS_JSON);
    }

    @AfterMethod
    public void tearDown() {
        DucklingClients.setDucklingClient(originalClient);
        MetaParser.unregisterLanguageParser("grel");
    }

    @Test
    public void testDateColumnGivesDateAndPresets() throws Exception {
        detectCommand.doGet(request, response);

        TestUtils.assertEqualsAsJson(writer.toString(), DATE_REPLY);
    }

    @Test
    public void testPriceColumnGivesPriceAndPricePresets() throws Exception {
        // Real Duckling (en_US) replies
        fakeClient.setPriceResult("$12", "12", "$");
        fakeClient.setPriceResult("12.50 EUR", "12.5", "EUR");
        fakeClient.setPriceResult("£5", "5", "£");
        Project prices = createProject(new String[] { "price" },
                new Serializable[][] { { "$12" }, { "12.50 EUR" }, { "£5" } });
        when(request.getParameter("project")).thenReturn(Long.toString(prices.id));
        when(request.getParameter("columnName")).thenReturn("price");

        detectCommand.doGet(request, response);

        TestUtils.assertEqualsAsJson(writer.toString(), "{\"type\":\"price\","
                + "\"presets\":[\"$1234.00\",\"1234.00 USD\",\"USD 1234.00\",\"$1,234.00\",\"1.234,00 €\"]}");
    }

    @Test
    public void testTemperatureColumnGivesTemperatureAndFourStylePresets() throws Exception {
        TidyUpTestSupport.addTemperatureResults(fakeClient);
        Project temperatures = createProject(new String[] { "temperature" },
                new Serializable[][] { { "72°F" }, { "22 C" }, { "22.2°C" } });
        when(request.getParameter("project")).thenReturn(Long.toString(temperatures.id));
        when(request.getParameter("columnName")).thenReturn("temperature");

        // [START] The dialog receives the agreed type and display styles without changing the project
        detectCommand.doGet(request, response);

        TestUtils.assertEqualsAsJson(writer.toString(), "{\"type\":\"temperature\","
                + "\"presets\":[\"22.2 °C\",\"22.2°C\",\"22.2 C\",\"22.2 degrees Celsius\"]}");
        assertEquals(temperatures.rows.get(0).getCellValue(0), "72°F");
        assertTrue(temperatures.history.getLastPastEntries(1).isEmpty());
        // [END]
    }

    @Test
    public void testNonDateColumnGivesUnsupported() throws Exception {
        when(request.getParameter("columnName")).thenReturn("name");

        detectCommand.doGet(request, response);

        TestUtils.assertEqualsAsJson(writer.toString(), UNSUPPORTED_REPLY);
    }

    @Test
    public void testBlankColumnGivesUnsupported() throws Exception {
        when(request.getParameter("columnName")).thenReturn("blank");

        detectCommand.doGet(request, response);

        TestUtils.assertEqualsAsJson(writer.toString(), UNSUPPORTED_REPLY);
        assertTrue(fakeClient.getRequests().isEmpty());
    }

    @Test
    public void testMixedColumnWithoutFilterGivesUnsupported() throws Exception {
        when(request.getParameter("columnName")).thenReturn("mixed");

        detectCommand.doGet(request, response);

        TestUtils.assertEqualsAsJson(writer.toString(), UNSUPPORTED_REPLY);
    }

    @Test
    public void testOnlySamplesRowsInTheCurrentFilter() throws Exception {
        when(request.getParameter("columnName")).thenReturn("mixed");
        when(request.getParameter("engine")).thenReturn(TidyUpTestSupport.KEEP_ROWS_JSON);

        detectCommand.doGet(request, response);

        TestUtils.assertEqualsAsJson(writer.toString(), DATE_REPLY);
    }

    @Test
    public void testDucklingFailingGivesError() throws Exception {
        fakeClient.setFailure(new IOException("Connection refused"));

        detectCommand.doGet(request, response);

        TestUtils.assertEqualsAsJson(writer.toString(), ERROR_REPLY);
    }

    @Test
    public void testDayFirstAsksDucklingInEnGb() throws Exception {
        when(request.getParameter("dayFirst")).thenReturn("true");

        detectCommand.doGet(request, response);

        assertTrue(fakeClient.getRequests().stream().allMatch(r -> "en_GB".equals(r.locale())));
        assertTrue(!fakeClient.getRequests().isEmpty());
    }

    @Test
    public void testNoClientGivesError() throws Exception {
        DucklingClients.setDucklingClient(null);

        detectCommand.doGet(request, response);

        TestUtils.assertEqualsAsJson(writer.toString(), ERROR_REPLY);
    }

    @Test
    public void testDoesNotChangeTheProject() throws Exception {
        detectCommand.doGet(request, response);

        assertEquals(project.rows.get(0).getCellValue(0), "3/14/2026");
        assertTrue(project.history.getLastPastEntries(1).isEmpty());
    }

    @Test
    public void testUnknownColumnGivesError() throws Exception {
        when(request.getParameter("columnName")).thenReturn("missing");

        detectCommand.doGet(request, response);

        assertErrorNotCSRF();
    }
}
