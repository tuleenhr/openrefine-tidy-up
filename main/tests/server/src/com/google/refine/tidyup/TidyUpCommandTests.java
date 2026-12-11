
package com.google.refine.tidyup;

import static org.mockito.Mockito.when;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertTrue;

import java.io.Serializable;
import java.util.Collections;

import com.fasterxml.jackson.databind.JsonNode;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import com.google.refine.browsing.Engine;
import com.google.refine.browsing.EngineConfig;
import com.google.refine.commands.Command;
import com.google.refine.commands.CommandTestBase;
import com.google.refine.model.Project;
import com.google.refine.util.ParsingUtilities;

public class TidyUpCommandTests extends CommandTestBase {

    private TidyUpCommand tidyUpCommand;
    private Project project;

    @BeforeMethod
    public void setUpCommand() {
        tidyUpCommand = new TidyUpCommand();
        project = createProject(new String[] { "date" },
                new Serializable[][] {
                        { "3/14/2026" }
                });
    }

    @Test
    public void testCreateOperationReadsParameters() throws Exception {
        when(request.getParameter("columnName")).thenReturn("date");
        when(request.getParameter("type")).thenReturn("date");
        when(request.getParameter("format")).thenReturn("dd/MM/yyyy");
        EngineConfig engineConfig = new EngineConfig(Collections.emptyList(), Engine.Mode.RowBased);

        TidyUpOperation operation = (TidyUpOperation) tidyUpCommand.createOperation(project, request, engineConfig);

        assertEquals(operation.getColumnName(), "date");
        assertEquals(operation.getType(), "date");
        assertEquals(operation.getFormat(), "dd/MM/yyyy");
    }

    @Test
    public void testCreateOperationReadsOptions() throws Exception {
        when(request.getParameter("columnName")).thenReturn("date");
        when(request.getParameter("type")).thenReturn("date");
        when(request.getParameter("format")).thenReturn("dd/MM/yyyy");
        when(request.getParameter("dayFirst")).thenReturn("true");
        when(request.getParameter("targetCurrency")).thenReturn("USD");
        EngineConfig engineConfig = new EngineConfig(Collections.emptyList(), Engine.Mode.RowBased);

        TidyUpOperation operation = (TidyUpOperation) tidyUpCommand.createOperation(project, request, engineConfig);

        assertTrue(operation.getOptions().isDayFirst());
        assertEquals(operation.getOptions().getTargetCurrency(), "USD");
        assertNull(operation.getOptions().getTargetUnit());
    }

    @Test
    public void testCreateTemperatureOperationReadsTargetUnit() throws Exception {
        when(request.getParameter("columnName")).thenReturn("date");
        when(request.getParameter("type")).thenReturn("temperature");
        when(request.getParameter("format")).thenReturn("22.2 °C");
        when(request.getParameter("targetUnit")).thenReturn("F");

        TidyUpOperation operation = (TidyUpOperation) tidyUpCommand.createOperation(project, request,
                new EngineConfig(Collections.emptyList(), Engine.Mode.RowBased));
        operation.validate();

        assertEquals(operation.getType(), "temperature");
        assertEquals(operation.getOptions().getTargetUnit(), "F");
    }

    @Test
    public void testCsrfProtection() throws Exception {
        when(request.getParameter("project")).thenReturn(Long.toString(project.id));

        tidyUpCommand.doPost(request, response);

        assertCSRFCheckFailed();
    }

    @Test
    public void testPendingReplyIdentifiesResultOfFastRun() throws Exception {
        DucklingClient original = DucklingClients.getDucklingClient();
        DucklingClients.setDucklingClient(TidyUpTestSupport.createDateClient());
        when(request.getParameter("csrf_token")).thenReturn(Command.csrfFactory.getFreshToken());
        when(request.getParameter("project")).thenReturn(Long.toString(project.id));
        when(request.getParameter("engine")).thenReturn(TidyUpTestSupport.ALL_ROWS_JSON);
        when(request.getParameter("columnName")).thenReturn("date");
        when(request.getParameter("type")).thenReturn("date");
        when(request.getParameter("format")).thenReturn("yyyy-MM-dd");
        try {
            tidyUpCommand.doPost(request, response);
            for (int waited = 0; project.processManager.hasPending() && waited < 5000; waited += 10) {
                Thread.sleep(10);
            }
            JsonNode reply = ParsingUtilities.mapper.readTree(writer.toString());
            assertEquals(reply.get("code").asText(), "pending");
            assertTrue(reply.hasNonNull("resultId"), "The initial reply must identify this run even if it already finished");
            assertEquals(TidyUpResults.INSTANCE.get(project.id, reply.get("resultId").asText()).status(), "done");
        } finally {
            DucklingClients.setDucklingClient(original);
        }
    }

    @Test
    public void testUnsupportedFormatGivesErrorAndChangesNothing() throws Exception {
        when(request.getParameter("csrf_token")).thenReturn(Command.csrfFactory.getFreshToken());
        when(request.getParameter("project")).thenReturn(Long.toString(project.id));
        when(request.getParameter("engine")).thenReturn("{\"mode\":\"row-based\",\"facets\":[]}");
        when(request.getParameter("columnName")).thenReturn("date");
        when(request.getParameter("type")).thenReturn("date");
        when(request.getParameter("format")).thenReturn("yyyy/dd/MM");

        tidyUpCommand.doPost(request, response);

        assertErrorNotCSRF();
        assertEquals(project.rows.get(0).getCellValue(0), "3/14/2026");
    }
}
