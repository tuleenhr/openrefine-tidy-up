
package com.google.refine.tidyup;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertSame;
import static org.testng.Assert.assertTrue;

import java.io.IOException;
import java.io.LineNumberReader;
import java.io.Serializable;
import java.io.StringReader;
import java.io.StringWriter;
import java.util.List;
import java.util.Properties;

import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.BeforeSuite;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

import com.google.refine.RefineTest;
import com.google.refine.browsing.EngineConfig;
import com.google.refine.expr.MetaParser;
import com.google.refine.grel.Parser;
import com.google.refine.history.Change;
import com.google.refine.history.History;
import com.google.refine.history.HistoryEntry;
import com.google.refine.model.Cell;
import com.google.refine.model.Project;
import com.google.refine.operations.OperationRegistry;
import com.google.refine.util.Pool;

public class TidyUpFlaggingTests extends RefineTest {

    private static final EngineConfig ALL_ROWS = EngineConfig.deserialize(TidyUpTestSupport.ALL_ROWS_JSON);
    private static final EngineConfig KEEP_ROWS = EngineConfig.deserialize(TidyUpTestSupport.KEEP_ROWS_JSON);

    private Project project;
    private FakeDucklingClient client;
    private DucklingClient originalClient;

    @BeforeSuite
    public void registerOperation() {
        OperationRegistry.registerOperation(getCoreModule(), "tidy-up", TidyUpOperation.class);
    }

    @BeforeMethod
    public void setUp() {
        MetaParser.registerLanguageParser("grel", "GREL", Parser.grelParser, "value");
        originalClient = DucklingClients.getDucklingClient();
        client = TidyUpTestSupport.createDateClient();
        // Existing fixtures were copied from real Duckling replies; no new fake-client behavior is needed.
        client.setPriceResult("$12", "12", "$");
        client.setPriceResult("$1,234.00", "1234", "$");
        TidyUpTestSupport.addTemperatureResults(client);
        DucklingClients.setDucklingClient(client);
    }

    @AfterMethod
    public void tearDown() {
        DucklingClients.setDucklingClient(originalClient);
        MetaParser.unregisterLanguageParser("grel");
    }

    @DataProvider
    public Object[][] types() {
        return new Object[][] {
                { "date", "yyyy-MM-dd", "3/14/2026", "2026-03-16", "hot", "2026-03-14" },
                { "price", "$1,234.00", "$12", "$1,234.00", "free", "$12.00" },
                { "temperature", "22.2°C", "72°F", "22.2°C", "hot", "72.0°F" }
        };
    }

    private TidyUpOperation.TidyUpProcess process(String type, String format, EngineConfig engine) throws Exception {
        TidyUpOperation operation = new TidyUpOperation(engine, "value", type, format);
        operation.validate();
        return (TidyUpOperation.TidyUpProcess) operation.createProcess(project, new Properties());
    }

    private List<Boolean> flags() {
        return project.rows.stream().map(row -> row.flagged).toList();
    }

    private List<Cell> cells() {
        return project.rows.stream().map(row -> row.getCell(0)).toList();
    }

    private void assertSameCells(List<Cell> expected) {
        for (int i = 0; i < expected.size(); i++) {
            assertSame(project.rows.get(i).getCell(0), expected.get(i));
        }
    }

    private void mixedProject(String source, String canonical, String unsupported) {
        project = createProject(new String[] { "value", "keep" }, new Serializable[][] {
                { source, "yes" }, { unsupported, "yes" }, { unsupported, "yes" }, { 42, "yes" },
                { canonical, "yes" }, { canonical, "yes" }, { "", "yes" }, { null, "yes" },
                { " \t ", "yes" }, { unsupported, "no" }, { source, "no" }
        });
        for (int row : new int[] { 0, 2, 5, 8 }) {
            project.rows.get(row).flagged = true;
        }
    }

    // [START] The same contract applies to every type: count cells, preserve successful/blank flags, undo everything
    @Test(dataProvider = "types")
    public void testPreparationCountsCellsWithoutModifyingProject(String type, String format, String source, String canonical,
            String unsupported, String formatted) throws Exception {
        mixedProject(source, canonical, unsupported);
        List<Cell> before = cells();
        List<Boolean> originalFlags = flags();

        TidyUpOperation.PreparedChanges prepared = process(type, format, ALL_ROWS)
                .prepareChanges(project.columnModel.getColumnByName("value"), client);

        assertEquals(prepared.cellChanges().size(), 2);
        assertEquals(prepared.flagChanges().size(), 3);
        assertEquals(prepared.unsuccessfulCellCount(), 4);
        assertSameCells(before);
        assertEquals(flags(), originalFlags);
        assertTrue(project.history.getLastPastEntries(1).isEmpty());
    }

    @Test(dataProvider = "types")
    public void testMixedResultsUndoRedo(String type, String format, String source, String canonical,
            String unsupported, String formatted) throws Exception {
        mixedProject(source, canonical, unsupported);
        List<Cell> before = cells();
        List<Boolean> originalFlags = flags();

        process(type, format, ALL_ROWS).run();

        assertNull(project.getProcessManager().getJsonExceptions());
        assertEquals(flags(), List.of(true, true, true, true, false, true, false, false, true, true, false));
        assertEquals(project.rows.get(0).getCellValue(0), formatted);
        assertEquals(project.rows.get(10).getCellValue(0), formatted);
        for (int i = 1; i < 10; i++) {
            assertSame(project.rows.get(i).getCell(0), before.get(i));
        }
        List<HistoryEntry> entries = project.history.getLastPastEntries(2);
        assertEquals(entries.size(), 1);
        assertEquals(entries.get(0).description,
                "Tidy Up 2 cells in column value to format " + format + "; 4 cells couldn't be changed");
        long entryID = entries.get(0).id;
        int requestCount = client.getRequests().size();
        assertEquals(requestCount, 3, "Only the source, canonical text and unsupported text are sent once each");
        client.setFailure(new IOException("Undo/redo must use stored changes"));

        project.history.undoRedo(0);
        assertSameCells(before);
        assertEquals(flags(), originalFlags);
        project.history.undoRedo(entryID);
        assertEquals(project.rows.get(0).getCellValue(0), formatted);
        assertEquals(flags(), List.of(true, true, true, true, false, true, false, false, true, true, false));
        assertEquals(client.getRequests().size(), requestCount);
    }

    @Test(dataProvider = "types")
    public void testFilteredRowsOnly(String type, String format, String source, String canonical,
            String unsupported, String formatted) throws Exception {
        mixedProject(source, canonical, unsupported);
        List<Cell> before = cells();
        List<Boolean> originalFlags = flags();

        process(type, format, KEEP_ROWS).run();

        assertEquals(project.rows.get(0).getCellValue(0), formatted);
        assertSame(project.rows.get(10).getCell(0), before.get(10));
        assertEquals(flags(), List.of(true, true, true, true, false, true, false, false, true, false, false));
        List<HistoryEntry> entries = project.history.getLastPastEntries(2);
        assertEquals(entries.size(), 1);
        assertEquals(entries.get(0).description,
                "Tidy Up 1 cells in column value to format " + format + "; 3 cells couldn't be changed");
        project.history.undoRedo(0);
        assertSameCells(before);
        assertEquals(flags(), originalFlags);
    }

    @Test(dataProvider = "types")
    public void testFlagOnlyHistoryPreservesExistingFlags(String type, String format, String source, String canonical,
            String unsupported, String formatted) throws Exception {
        project = createProject(new String[] { "value" }, new Serializable[][] { { unsupported }, { unsupported } });
        project.rows.get(1).flagged = true;
        List<Cell> before = cells();

        process(type, format, ALL_ROWS).run();

        assertSameCells(before);
        assertEquals(flags(), List.of(true, true));
        List<HistoryEntry> entries = project.history.getLastPastEntries(2);
        assertEquals(entries.size(), 1);
        assertEquals(entries.get(0).description,
                "Tidy Up 0 cells in column value to format " + format + "; 2 cells couldn't be changed");
        long entryID = entries.get(0).id;
        assertEquals(client.getRequests().size(), 1);
        project.history.undoRedo(0);
        assertEquals(flags(), List.of(false, true));
        project.history.undoRedo(entryID);
        assertEquals(flags(), List.of(true, true));
    }

    @Test(dataProvider = "types")
    public void testAlreadyFlaggedUnsupportedCellsCreateNoHistory(String type, String format, String source, String canonical,
            String unsupported, String formatted) throws Exception {
        project = createProject(new String[] { "value" }, new Serializable[][] { { unsupported }, { unsupported } });
        project.rows.forEach(row -> row.flagged = true);

        TidyUpOperation.PreparedChanges prepared = process(type, format, ALL_ROWS)
                .prepareChanges(project.columnModel.getColumnByName("value"), client);
        assertEquals(prepared.unsuccessfulCellCount(), 2);
        assertTrue(prepared.cellChanges().isEmpty());
        assertTrue(prepared.flagChanges().isEmpty());

        process(type, format, ALL_ROWS).run();

        assertEquals(flags(), List.of(true, true));
        assertNull(project.getProcessManager().getJsonExceptions());
        assertTrue(project.history.getLastPastEntries(1).isEmpty());
    }
    // [END]

    @Test
    public void testSuccessfulChangesKeepExistingDescription() throws Exception {
        project = createProject(new String[] { "value" }, new Serializable[][] { { "3/14/2026" } });

        process("date", "yyyy-MM-dd", ALL_ROWS).run();

        assertEquals(project.rows.get(0).getCellValue(0), "2026-03-14");
        assertEquals(flags(), List.of(false));
        assertEquals(project.history.getLastPastEntries(1).get(0).description,
                "Tidy Up 1 cells in column value to format yyyy-MM-dd");
    }

    @Test
    public void testBlanksAndCanonicalValuesHaveZeroUnsuccessfulCount() throws Exception {
        project = createProject(new String[] { "value" },
                new Serializable[][] { { "" }, { null }, { " \t " }, { "2026-03-16" } });
        project.rows.get(1).flagged = true;

        TidyUpOperation.PreparedChanges prepared = process("date", "yyyy-MM-dd", ALL_ROWS)
                .prepareChanges(project.columnModel.getColumnByName("value"), client);

        assertEquals(prepared.unsuccessfulCellCount(), 0);
        assertTrue(prepared.cellChanges().isEmpty());
        assertTrue(prepared.flagChanges().isEmpty());
        assertEquals(flags(), List.of(false, true, false, false));
        assertEquals(client.getRequests(), List.of(new FakeDucklingClient.Request("2026-03-16", "en_US")));
    }

    // [START] Errors and cancellation discard both kinds of prepared change
    @Test(dataProvider = "types")
    public void testFailureAfterUnsupportedAndReadableValuesChangesNothing(String type, String format, String source,
            String canonical, String unsupported, String formatted) throws Exception {
        project = createProject(new String[] { "value" }, new Serializable[][] { { unsupported }, { source }, { canonical } });
        project.rows.get(2).flagged = true;
        List<Cell> before = cells();
        DucklingClients.setDucklingClient((text, locale) -> {
            if (canonical.equals(text)) {
                throw new IOException("Service failed after preparing flags and values");
            }
            return client.parse(text, locale);
        });

        process(type, format, ALL_ROWS).run();

        assertSameCells(before);
        assertEquals(flags(), List.of(false, false, true));
        assertEquals(project.getProcessManager().getJsonExceptions().get(0).message, "Couldn't reach API");
        assertTrue(project.history.getLastPastEntries(1).isEmpty());
    }

    @Test(dataProvider = "types")
    public void testCancelAfterUnsupportedAndReadableValuesChangesNothing(String type, String format, String source,
            String canonical, String unsupported, String formatted) throws Exception {
        project = createProject(new String[] { "value" }, new Serializable[][] { { unsupported }, { source }, { canonical } });
        List<Cell> before = cells();
        TidyUpOperation.TidyUpProcess process = process(type, format, ALL_ROWS);
        DucklingClients.setDucklingClient((text, locale) -> {
            if (canonical.equals(text)) {
                process.cancel();
            }
            return client.parse(text, locale);
        });

        process.run();

        assertSameCells(before);
        assertEquals(flags(), List.of(false, false, false));
        assertNull(project.getProcessManager().getJsonExceptions());
        assertTrue(project.history.getLastPastEntries(1).isEmpty());
    }
    // [END]

    @Test
    public void testSavedHistoryChangeRestoresBothValuesAndFlags() throws Exception {
        mixedProject("72°F", "22.2°C", "hot");
        List<Cell> before = cells();
        List<Boolean> originalFlags = flags();
        process("temperature", "22.2°C", ALL_ROWS).run();
        Change applied = project.history.getLastPastEntries(1).get(0).getChange();
        StringWriter writer = new StringWriter();
        Pool pool = new Pool();
        History.writeOneChange(writer, applied, pool);
        Change restored = History.readOneChange(new LineNumberReader(new StringReader(writer.toString())), pool);

        restored.revert(project);
        assertEquals(project.rows.get(0).getCellValue(0), before.get(0).value);
        assertEquals(flags(), originalFlags);
        restored.apply(project);
        assertEquals(project.rows.get(0).getCellValue(0), "72.0°F");
        assertEquals(flags(), List.of(true, true, true, true, false, true, false, false, true, true, false));
    }
}
