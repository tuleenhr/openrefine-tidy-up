
package com.google.refine.tidyup;

import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.when;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNotEquals;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertSame;
import static org.testng.Assert.assertTrue;

import java.io.IOException;
import java.io.PrintWriter;
import java.io.Serializable;
import java.util.Properties;

import com.fasterxml.jackson.databind.JsonNode;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.BeforeSuite;
import org.testng.annotations.Test;

import com.google.refine.browsing.EngineConfig;
import com.google.refine.commands.CommandTestBase;
import com.google.refine.model.Cell;
import com.google.refine.model.Project;
import com.google.refine.operations.OperationRegistry;
import com.google.refine.util.ParsingUtilities;

public class TidyUpResultCommandTests extends CommandTestBase {

    private Project project;
    private FakeDucklingClient client;
    private DucklingClient originalClient;

    @BeforeSuite
    public void registerOperation() {
        OperationRegistry.registerOperation(getCoreModule(), "tidy-up", TidyUpOperation.class);
    }

    @BeforeMethod
    public void setUp() {
        originalClient = DucklingClients.getDucklingClient();
        client = TidyUpTestSupport.createDateClient();
        // Real ISO-date reply already captured in TidyUpFormatterTests; needed when a second run reads the first
        // output.
        client.setResult("2026-03-14",
                new DucklingEntity("time", "2026-03-14T00:00:00.000-07:00", "day", "2026-03-14"),
                new DucklingEntity("phone-number", "20260314", null, "2026-03-14"));
        // "hot" has no entities in the previously captured real Duckling reply.
        client.setResult("hot");
        DucklingClients.setDucklingClient(client);
        values("3/14/2026", "hot", "hot");
    }

    @AfterMethod
    public void tearDown() {
        DucklingClients.setDucklingClient(originalClient);
    }

    private void values(Serializable... values) {
        Serializable[][] rows = new Serializable[values.length][1];
        for (int i = 0; i < values.length; i++) {
            rows[i][0] = values[i];
        }
        project = createProject(new String[] { "date" }, rows);
    }

    private TidyUpOperation.TidyUpProcess process() throws Exception {
        TidyUpOperation operation = new TidyUpOperation(EngineConfig.deserialize(TidyUpTestSupport.ALL_ROWS_JSON),
                "date", "date", "yyyy-MM-dd");
        operation.validate();
        return (TidyUpOperation.TidyUpProcess) operation.createProcess(project, new Properties());
    }

    private JsonNode result(Project resultProject, String resultID) throws Exception {
        writer.getBuffer().setLength(0);
        when(response.getWriter()).thenReturn(new PrintWriter(writer));
        when(request.getParameter("project")).thenReturn(Long.toString(resultProject.id));
        when(request.getParameter("resultId")).thenReturn(resultID);
        new TidyUpResultCommand().doGet(request, response);
        return ParsingUtilities.mapper.readTree(writer.toString());
    }

    @Test
    public void testCompletedRunHasCountAndOnlyUndoSummary() throws Exception {
        TidyUpOperation.TidyUpProcess process = process();
        process.run();
        int requests = client.getRequests().size();

        JsonNode result = result(project, process.getResultID());

        assertEquals(result.get("status").asText(), "done");
        assertEquals(result.get("unsuccessfulCellCount").asInt(), 2);
        JsonNode history = result.get("historyEntry");
        assertEquals(history.get("id").asLong(), project.history.getLastPastEntries(1).get(0).id);
        assertEquals(history.get("description").asText(),
                "Tidy Up 1 cells in column date to format yyyy-MM-dd; 2 cells couldn't be changed");
        assertEquals(history.size(), 2, "A summary must not serialize the operation or cell changes");
        assertTrue(result.equals(result(project, process.getResultID())), "Reading a result is idempotent");
        assertEquals(client.getRequests().size(), requests);
        assertEquals(project.history.getLastPastEntries(2).size(), 1);
        assertTrue(project.rows.get(1).flagged);
    }

    @Test
    public void testAlreadyFlaggedUnsupportedValuesStillHaveCountWithoutHistory() throws Exception {
        values("hot", "hot");
        project.rows.forEach(row -> row.flagged = true);
        Cell original = project.rows.get(0).getCell(0);
        TidyUpOperation.TidyUpProcess process = process();
        process.run();

        JsonNode result = result(project, process.getResultID());

        assertEquals(result.get("status").asText(), "done");
        assertEquals(result.get("unsuccessfulCellCount").asInt(), 2);
        assertFalse(result.has("historyEntry"));
        assertTrue(project.history.getLastPastEntries(1).isEmpty());
        assertSame(project.rows.get(0).getCell(0), original);
        assertTrue(project.rows.get(0).flagged);
    }

    @Test
    public void testSuccessfulRunHasZeroCountAndUndoEntry() throws Exception {
        values("3/14/2026");
        TidyUpOperation.TidyUpProcess process = process();
        process.run();

        JsonNode result = result(project, process.getResultID());

        assertEquals(result.get("status").asText(), "done");
        assertEquals(result.get("unsuccessfulCellCount").asInt(), 0);
        assertTrue(result.has("historyEntry"));
    }

    @Test
    public void testBlankAndCanonicalRunHasZeroCountWithoutHistory() throws Exception {
        values("2026-03-16", "", null, " \t ");
        TidyUpOperation.TidyUpProcess process = process();
        process.run();

        JsonNode result = result(project, process.getResultID());

        assertEquals(result.get("status").asText(), "done");
        assertEquals(result.get("unsuccessfulCellCount").asInt(), 0);
        assertFalse(result.has("historyEntry"));
        assertTrue(project.history.getLastPastEntries(1).isEmpty());
    }

    @Test
    public void testRunsInOneProjectHaveSeparateResults() throws Exception {
        TidyUpOperation.TidyUpProcess first = process();
        first.run();
        project.rows.get(1).setCell(0, new Cell("2026-03-16", null));
        TidyUpOperation.TidyUpProcess second = process();
        second.run();

        assertNotEquals(first.getResultID(), second.getResultID());
        assertEquals(result(project, first.getResultID()).get("status").asText(), "done");
        assertEquals(result(project, second.getResultID()).get("status").asText(), "done");
        assertEquals(result(project, first.getResultID()).get("unsuccessfulCellCount").asInt(), 2);
        assertEquals(result(project, second.getResultID()).get("unsuccessfulCellCount").asInt(), 1);
    }

    @Test
    public void testResultCannotBeReadThroughAnotherProject() throws Exception {
        TidyUpOperation.TidyUpProcess process = process();
        process.run();
        Project other = createProject(new String[] { "date" }, new Serializable[][] { { "hot" } });

        assertEquals(result(other, process.getResultID()).toString(), "{\"status\":\"unavailable\"}");
    }

    @Test
    public void testResultIsAvailableBeforeProcessLeavesQueue() throws Exception {
        project.processManager = spy(project.processManager);
        TidyUpOperation.TidyUpProcess process = process();
        doAnswer(invocation -> {
            assertNotNull(TidyUpResults.INSTANCE.get(project.id, process.getResultID()));
            return invocation.callRealMethod();
        }).when(project.processManager).onDoneProcess(process);

        process.run();
    }

    @Test
    public void testPendingRunHasNoCompletedResult() throws Exception {
        process().run();
        TidyUpOperation.TidyUpProcess process = process();

        assertEquals(result(project, process.getResultID()).toString(), "{\"status\":\"unavailable\"}");
    }

    @Test
    public void testFailedRunHasNoCompletedResult() throws Exception {
        client.setFailure(new IOException("Duckling unavailable"));
        TidyUpOperation.TidyUpProcess process = process();
        process.run();

        assertEquals(result(project, process.getResultID()).toString(), "{\"status\":\"unavailable\"}");
        assertTrue(project.history.getLastPastEntries(1).isEmpty());
        assertEquals(project.processManager.getJsonExceptions().get(0).message, "Couldn't reach API");
    }

    @Test
    public void testCanceledRunHasNoCompletedResult() throws Exception {
        TidyUpOperation.TidyUpProcess process = process();
        DucklingClients.setDucklingClient((text, locale) -> {
            process.cancel();
            return client.parse(text, locale);
        });
        process.run();

        assertEquals(result(project, process.getResultID()).toString(), "{\"status\":\"unavailable\"}");
        assertTrue(project.history.getLastPastEntries(1).isEmpty());
    }

    @Test
    public void testUnknownRunIsUnavailable() throws Exception {
        assertEquals(result(project, "unknown").toString(), "{\"status\":\"unavailable\"}");
    }

    @Test
    public void testMissingResultIDGivesCommandError() throws Exception {
        assertEquals(result(project, null).get("code").asText(), "error");
        assertErrorNotCSRF();
    }
}
