
package com.google.refine.tidyup;

import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertSame;
import static org.testng.Assert.assertThrows;
import static org.testng.Assert.assertTrue;

import java.io.IOException;
import java.io.Serializable;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;

import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.BeforeSuite;
import org.testng.annotations.Test;

import com.google.refine.RefineTest;
import com.google.refine.browsing.EngineConfig;
import com.google.refine.expr.MetaParser;
import com.google.refine.grel.Parser;
import com.google.refine.history.HistoryEntry;
import com.google.refine.model.Cell;
import com.google.refine.model.ColumnsDiff;
import com.google.refine.model.Project;
import com.google.refine.model.changes.CellChange;
import com.google.refine.operations.OperationRegistry;
import com.google.refine.util.ParsingUtilities;
import com.google.refine.util.TestUtils;

public class TidyUpOperationTests extends RefineTest {

    // [START] Reuse the shared engine configurations for operation tests
    private static final EngineConfig ALL_ROWS = EngineConfig.deserialize(TidyUpTestSupport.ALL_ROWS_JSON);
    private static final EngineConfig KEEP_ROWS = EngineConfig.deserialize(TidyUpTestSupport.KEEP_ROWS_JSON);
    // [END]

    private Project project;
    private FakeDucklingClient fakeClient;
    private DucklingClient originalClient;
    private FakeRatesClient fakeRates;
    private RatesClient originalRates;

    @BeforeSuite
    public void registerOperation() {
        OperationRegistry.registerOperation(getCoreModule(), "tidy-up", TidyUpOperation.class);
    }

    @BeforeMethod
    public void setUp() {
        MetaParser.registerLanguageParser("grel", "GREL", Parser.grelParser, "value");

        originalClient = DucklingClients.getDucklingClient();
        fakeClient = TidyUpTestSupport.createDateClient();
        DucklingClients.setDucklingClient(fakeClient);
        originalRates = RatesClients.getRatesClient();
        fakeRates = new FakeRatesClient();
        RatesClients.setRatesClient(fakeRates);

        project = createProject(new String[] { "date", "keep" },
                new Serializable[][] {
                        { "3/14/2026", "yes" },
                        { "March 15, 2026", "no" },
                        { "2026-03-16", "yes" },
                        { "not a date", "yes" },
                        { "", "yes" },
                        { null, "yes" },
                        { 42, "yes" },
                        { "3/14/2026", "no" }
                });
    }

    @AfterMethod
    public void tearDown() {
        DucklingClients.setDucklingClient(originalClient);
        RatesClients.setRatesClient(originalRates);
        MetaParser.unregisterLanguageParser("grel");
    }

    private TidyUpOperation.TidyUpProcess createProcess(TidyUpOperation operation) throws Exception {
        operation.validate();
        return (TidyUpOperation.TidyUpProcess) operation.createProcess(project, new Properties());
    }

    private List<CellChange> createCellChanges(TidyUpOperation operation) throws Exception {
        return createProcess(operation).prepareChanges(project.columnModel.getColumnByName("date"), fakeClient).cellChanges();
    }

    @Test
    public void testAlreadyFormattedDatesFinishWithoutHistory() throws Exception {
        project = createProject(new String[] { "date" }, new Serializable[][] { { "2026-03-16" } });
        Cell originalCell = project.rows.get(0).getCell(0);
        project.rows.get(0).flagged = true;
        project.processManager = spy(project.processManager);
        TidyUpOperation.TidyUpProcess process = createProcess(new TidyUpOperation(ALL_ROWS, "date", "date", "yyyy-MM-dd"));

        // [START] A successful run with already-formatted dates finishes without recording a change
        process.run();

        verify(project.processManager).onDoneProcess(process);
        assertNull(project.getProcessManager().getJsonExceptions());
        assertEquals(project.rows.get(0).getCellValue(0), "2026-03-16");
        assertSame(project.rows.get(0).getCell(0), originalCell);
        assertTrue(project.rows.get(0).flagged);
        assertTrue(project.history.getLastPastEntries(1).isEmpty());
        // [END]
    }

    @Test
    public void testBlankValuesAreSkippedWithoutRequestsOrChanges() throws Exception {
        project = createProject(new String[] { "date" }, new Serializable[][] { { " \t " }, { "" }, { null } });
        List<Cell> originalCells = project.rows.stream().map(row -> row.getCell(0)).toList();
        project.rows.get(0).flagged = true;

        // [START] Common blank handling preserves whitespace and user flags without contacting Duckling
        createProcess(new TidyUpOperation(ALL_ROWS, "date", "date", "yyyy-MM-dd")).run();

        assertTrue(fakeClient.getRequests().isEmpty());
        assertTrue(project.history.getLastPastEntries(1).isEmpty());
        assertNull(project.getProcessManager().getJsonExceptions());
        for (int rowIndex = 0; rowIndex < project.rows.size(); rowIndex++) {
            assertSame(project.rows.get(rowIndex).getCell(0), originalCells.get(rowIndex));
            assertEquals(project.rows.get(rowIndex).flagged, rowIndex == 0);
        }
        // [END]
    }

    @Test
    public void testUnreadableValuesFinishWithFlagOnlyHistory() throws Exception {
        project = createProject(new String[] { "date" }, new Serializable[][] { { "not a date" } });
        project.processManager = spy(project.processManager);
        TidyUpOperation.TidyUpProcess process = createProcess(new TidyUpOperation(ALL_ROWS, "date", "date", "yyyy-MM-dd"));

        // [START] Unreadable values keep their cells and record a flag-only change
        process.run();

        verify(project.processManager).onDoneProcess(process);
        assertNull(project.getProcessManager().getJsonExceptions());
        assertEquals(project.rows.get(0).getCellValue(0), "not a date");
        assertTrue(project.rows.get(0).flagged);
        assertEquals(project.history.getLastPastEntries(1).size(), 1);
        // [END]
    }

    @Test
    public void testOneHistoryEntryCanUndoAndRedoWithoutCallingDuckling() throws Exception {
        Project original = createProject(new String[] { "date", "keep" },
                new Serializable[][] {
                        { "3/14/2026", "yes" },
                        { "March 15, 2026", "no" },
                        { "2026-03-16", "yes" },
                        { "not a date", "yes" },
                        { "", "yes" },
                        { null, "yes" },
                        { 42, "yes" },
                        { "3/14/2026", "no" }
                });
        Project formatted = createProject(new String[] { "date", "keep" },
                new Serializable[][] {
                        { "2026-03-14", "yes" },
                        { "2026-03-15", "no" },
                        { "2026-03-16", "yes" },
                        { "not a date", "yes" },
                        { "", "yes" },
                        { null, "yes" },
                        { 42, "yes" },
                        { "2026-03-14", "no" }
                });

        // [START] Apply, undo and redo the whole column through a single history entry
        createProcess(new TidyUpOperation(ALL_ROWS, "date", "date", "yyyy-MM-dd")).run();

        List<HistoryEntry> entries = project.history.getLastPastEntries(2);
        assertEquals(entries.size(), 1);
        assertEquals(entries.get(0).description, "Tidy Up 3 cells in column date to format yyyy-MM-dd; 2 cells couldn't be changed");
        long historyEntryID = entries.get(0).id;
        assertProjectEquals(project, formatted);
        int requestCount = fakeClient.getRequests().size();
        fakeClient.setFailure(new IOException("Duckling is unavailable during undo and redo"));

        project.history.undoRedo(0);
        assertProjectEquals(project, original);
        assertTrue(project.history.getLastPastEntries(1).isEmpty());

        project.history.undoRedo(historyEntryID);
        assertProjectEquals(project, formatted);
        assertEquals(project.history.getLastPastEntries(2).size(), 1);
        assertEquals(fakeClient.getRequests().size(), requestCount);
        // [END]
    }

    @Test
    public void testFilteredHistoryDescriptionAndUndoRedo() throws Exception {
        List<Cell> originalCells = project.rows.stream().map(row -> row.getCell(0)).toList();
        Project formatted = createProject(new String[] { "date", "keep" },
                new Serializable[][] {
                        { "March 14, 2026", "yes" },
                        { "March 15, 2026", "no" },
                        { "March 16, 2026", "yes" },
                        { "not a date", "yes" },
                        { "", "yes" },
                        { null, "yes" },
                        { 42, "yes" },
                        { "3/14/2026", "no" }
                });

        // [START] Apply, describe, undo and redo only the changes within the current filter
        createProcess(new TidyUpOperation(KEEP_ROWS, "date", "date", "MMMM d, yyyy")).run();

        List<HistoryEntry> entries = project.history.getLastPastEntries(2);
        assertEquals(entries.size(), 1);
        assertEquals(entries.get(0).description, "Tidy Up 2 cells in column date to format MMMM d, yyyy; 2 cells couldn't be changed");
        long historyEntryID = entries.get(0).id;
        assertProjectEquals(project, formatted);

        project.history.undoRedo(0);
        for (int rowIndex = 0; rowIndex < project.rows.size(); rowIndex++) {
            assertSame(project.rows.get(rowIndex).getCell(0), originalCells.get(rowIndex));
            assertEquals(project.rows.get(rowIndex).getCellValue(1), formatted.rows.get(rowIndex).getCellValue(1));
        }
        assertTrue(project.history.getLastPastEntries(1).isEmpty());

        project.history.undoRedo(historyEntryID);
        assertProjectEquals(project, formatted);
        assertEquals(project.history.getLastPastEntries(2).size(), 1);
        // [END]
    }

    @Test
    public void testRewritesReadableDatesInTheChosenFormat() throws Exception {
        List<CellChange> cellChanges = createCellChanges(new TidyUpOperation(ALL_ROWS, "date", "date", "yyyy-MM-dd"));

        assertEquals(cellChanges.size(), 3);
        assertEquals(cellChanges.get(0).row, 0);
        assertEquals(cellChanges.get(0).oldCell.value, "3/14/2026");
        assertEquals(cellChanges.get(0).newCell.value, "2026-03-14");
        assertEquals(cellChanges.get(1).row, 7);
        assertEquals(cellChanges.get(1).newCell.value, "2026-03-14");
        assertEquals(cellChanges.get(2).row, 1);
        assertEquals(cellChanges.get(2).newCell.value, "2026-03-15");
    }

    @Test
    public void testLeavesUnreadableAndAlreadyFormattedValuesUnchanged() throws Exception {
        List<CellChange> cellChanges = createCellChanges(new TidyUpOperation(ALL_ROWS, "date", "date", "yyyy-MM-dd"));

        for (CellChange cellChange : cellChanges) {
            assertTrue(cellChange.row != 2 && cellChange.row != 3, "row " + cellChange.row + " should not change");
        }
    }

    @Test
    public void testSendsEachDistinctTextValueOnceInEnglishLocale() throws Exception {
        createCellChanges(new TidyUpOperation(ALL_ROWS, "date", "date", "yyyy-MM-dd"));

        assertEquals(fakeClient.getRequests(), List.of(
                new FakeDucklingClient.Request("3/14/2026", "en_US"),
                new FakeDucklingClient.Request("March 15, 2026", "en_US"),
                new FakeDucklingClient.Request("2026-03-16", "en_US"),
                new FakeDucklingClient.Request("not a date", "en_US")));
    }

    @Test
    public void testOnlyChangesFilteredRows() throws Exception {
        List<CellChange> cellChanges = createCellChanges(new TidyUpOperation(KEEP_ROWS, "date", "date", "MMMM d, yyyy"));

        assertEquals(cellChanges.size(), 2);
        assertEquals(cellChanges.get(0).row, 0);
        assertEquals(cellChanges.get(0).newCell.value, "March 14, 2026");
        assertEquals(cellChanges.get(1).row, 2);
        assertEquals(cellChanges.get(1).newCell.value, "March 16, 2026");
    }

    @Test
    public void testOnlyChangesValuesThatAreAWholeDateWithAYear() throws Exception {
        project = createProject(new String[] { "date" },
                new Serializable[][] { { "3/14/2026" }, { "Paid on Mar 5, 2026" }, { "yesterday" }, { "Mar 5" }, { "March 14, 2026" } });
        fakeClient.setResult("3/14/2026", TidyUpFormatterTests.SLASHED_MARCH_14_REPLY);
        fakeClient.setResult("Paid on Mar 5, 2026", TidyUpFormatterTests.PAID_ON_MARCH_5_REPLY);
        fakeClient.setResult("yesterday", TidyUpFormatterTests.YESTERDAY_REPLY);
        fakeClient.setResult("Mar 5", TidyUpFormatterTests.MAR_5_REPLY);
        fakeClient.setResult("March 14, 2026", TidyUpFormatterTests.WRITTEN_MARCH_14_REPLY);
        Project formatted = createProject(new String[] { "date" },
                new Serializable[][] { { "2026-03-14" }, { "Paid on Mar 5, 2026" }, { "yesterday" }, { "Mar 5" }, { "2026-03-14" } });

        // [START] Only the dates that make up the whole cell and include a year are rewritten
        createProcess(new TidyUpOperation(ALL_ROWS, "date", "date", "yyyy-MM-dd")).run();

        assertProjectEquals(project, formatted);
        List<HistoryEntry> entries = project.history.getLastPastEntries(2);
        assertEquals(entries.size(), 1);
        assertEquals(entries.get(0).description, "Tidy Up 2 cells in column date to format yyyy-MM-dd; 3 cells couldn't be changed");
        // [END]
    }

    @Test
    public void testReadsDatesDayFirstWhenTheUserChoseIt() throws Exception {
        project = createProject(new String[] { "date" }, new Serializable[][] { { "14/03/2026" }, { "03/05/2026" } });
        fakeClient.setResult("14/03/2026", TidyUpFormatterTests.DAY_FIRST_MARCH_14_REPLY);
        fakeClient.setResult("03/05/2026", TidyUpFormatterTests.DAY_FIRST_MAY_3_REPLY);
        Project formatted = createProject(new String[] { "date" }, new Serializable[][] { { "2026-03-14" }, { "2026-05-03" } });

        // [START] Day-first dates are read by asking Duckling in en_GB for every value
        createProcess(new TidyUpOperation(ALL_ROWS, "date", "date", "yyyy-MM-dd", TidyUpFormatterTests.DAY_FIRST)).run();

        assertProjectEquals(project, formatted);
        assertEquals(fakeClient.getRequests(), List.of(
                new FakeDucklingClient.Request("14/03/2026", "en_GB"),
                new FakeDucklingClient.Request("03/05/2026", "en_GB")));
        // [END]
    }

    @Test
    public void testDucklingFailingReportsErrorAndChangesNothing() throws Exception {
        fakeClient.setFailure(new IOException("Connection refused"));
        TidyUpOperation.TidyUpProcess process = createProcess(new TidyUpOperation(ALL_ROWS, "date", "date", "yyyy-MM-dd"));

        process.run();

        assertEquals(project.getProcessManager().getJsonExceptions().get(0).message, "Couldn't reach API");
        assertEquals(project.rows.get(0).getCellValue(0), "3/14/2026");
        assertTrue(project.history.getLastPastEntries(1).isEmpty());
    }

    @Test
    public void testFailureAfterFormattingAValueLeavesCellsAndHistoryUnchanged() throws Exception {
        List<Cell> originalCells = project.rows.stream().map(row -> row.getCell(0)).toList();
        DucklingClients.setDucklingClient((text, locale) -> {
            if ("March 15, 2026".equals(text)) {
                throw new IOException("Connection lost after the first value");
            }
            return fakeClient.parse(text, locale);
        });

        // [START] Discard prepared changes if a later Duckling request fails
        createProcess(new TidyUpOperation(ALL_ROWS, "date", "date", "yyyy-MM-dd")).run();

        assertEquals(fakeClient.getRequests(), List.of(new FakeDucklingClient.Request("3/14/2026", "en_US")));
        assertEquals(project.getProcessManager().getJsonExceptions().get(0).message, "Couldn't reach API");
        for (int rowIndex = 0; rowIndex < project.rows.size(); rowIndex++) {
            assertSame(project.rows.get(rowIndex).getCell(0), originalCells.get(rowIndex));
        }
        assertTrue(project.history.getLastPastEntries(1).isEmpty());
        // [END]
    }

    @Test
    public void testUnreadableDucklingValueLeavesOnlyThatCellUnchanged() throws Exception {
        fakeClient.setDateResult("March 15, 2026", "not a timestamp");

        createProcess(new TidyUpOperation(ALL_ROWS, "date", "date", "yyyy-MM-dd")).run();

        assertNull(project.getProcessManager().getJsonExceptions());
        assertEquals(project.rows.get(0).getCellValue(0), "2026-03-14");
        assertEquals(project.rows.get(1).getCellValue(0), "March 15, 2026");
        assertEquals(project.history.getLastPastEntries(2).size(), 1);
    }

    @Test
    public void testUnexpectedErrorReportsFailureAndChangesNothing() throws Exception {
        List<Cell> originalCells = project.rows.stream().map(row -> row.getCell(0)).toList();
        DucklingClients.setDucklingClient((text, locale) -> {
            throw new IllegalStateException("unexpected reply");
        });

        createProcess(new TidyUpOperation(ALL_ROWS, "date", "date", "yyyy-MM-dd")).run();

        assertEquals(project.getProcessManager().getJsonExceptions().get(0).message, "Tidy Up failed: unexpected reply");
        for (int rowIndex = 0; rowIndex < project.rows.size(); rowIndex++) {
            assertSame(project.rows.get(rowIndex).getCell(0), originalCells.get(rowIndex));
        }
        assertTrue(project.history.getLastPastEntries(1).isEmpty());
    }

    @Test
    public void testUnexpectedErrorAfterCancelReportsNoError() throws Exception {
        TidyUpOperation.TidyUpProcess process = createProcess(new TidyUpOperation(ALL_ROWS, "date", "date", "yyyy-MM-dd"));
        DucklingClients.setDucklingClient((text, locale) -> {
            process.cancel();
            throw new IllegalStateException("unexpected reply");
        });

        process.run();

        assertNull(project.getProcessManager().getJsonExceptions());
        assertEquals(project.rows.get(0).getCellValue(0), "3/14/2026");
    }

    @Test
    public void testUnexpectedErrorOnItsOwnThreadLeavesTheQueue() throws Exception {
        DucklingClients.setDucklingClient((text, locale) -> {
            throw new IllegalStateException("unexpected reply");
        });
        TidyUpOperation.TidyUpProcess process = createProcess(new TidyUpOperation(ALL_ROWS, "date", "date", "yyyy-MM-dd"));

        // [START] Queue the process like Apply does, then wait for its thread to end
        project.processManager.queueProcess(process);
        for (int waited = 0; process.isRunning() && waited < 5000; waited += 100) {
            Thread.sleep(100);
        }
        // [END]

        assertFalse(process.isRunning());
        assertFalse(project.getProcessManager().hasPending());
        assertEquals(project.getProcessManager().getJsonExceptions().get(0).message, "Tidy Up failed: unexpected reply");
    }

    @Test
    public void testNoClientReportsErrorAndChangesNothing() throws Exception {
        DucklingClients.setDucklingClient(null);
        TidyUpOperation.TidyUpProcess process = createProcess(new TidyUpOperation(ALL_ROWS, "date", "date", "yyyy-MM-dd"));

        process.run();

        assertEquals(project.getProcessManager().getJsonExceptions().get(0).message, "Couldn't reach API");
        assertEquals(project.rows.get(0).getCellValue(0), "3/14/2026");
        assertTrue(fakeClient.getRequests().isEmpty());
    }

    @Test
    public void testCancelWhileCallingDucklingReportsNoError() throws Exception {
        TidyUpOperation.TidyUpProcess process = createProcess(new TidyUpOperation(ALL_ROWS, "date", "date", "yyyy-MM-dd"));
        // Cancelling interrupts the thread, which makes the HTTP call fail
        DucklingClients.setDucklingClient((text, locale) -> {
            process.cancel();
            throw new IOException("interrupted");
        });

        process.run();

        assertNull(project.getProcessManager().getJsonExceptions());
        assertEquals(project.rows.get(0).getCellValue(0), "3/14/2026");
    }

    @Test
    public void testCancelWithNormalClientReturnLeavesCellsAndHistoryUnchanged() throws Exception {
        List<Cell> originalCells = project.rows.stream().map(row -> row.getCell(0)).toList();
        TidyUpOperation.TidyUpProcess process = createProcess(new TidyUpOperation(ALL_ROWS, "date", "date", "yyyy-MM-dd"));
        DucklingClients.setDucklingClient((text, locale) -> {
            if ("March 15, 2026".equals(text)) {
                process.cancel();
            }
            return fakeClient.parse(text, locale);
        });

        // [START] Discard prepared changes when cancellation does not throw an exception
        process.run();

        assertEquals(fakeClient.getRequests(), List.of(
                new FakeDucklingClient.Request("3/14/2026", "en_US"),
                new FakeDucklingClient.Request("March 15, 2026", "en_US")));
        assertNull(project.getProcessManager().getJsonExceptions());
        for (int rowIndex = 0; rowIndex < project.rows.size(); rowIndex++) {
            assertSame(project.rows.get(rowIndex).getCell(0), originalCells.get(rowIndex));
        }
        assertTrue(project.history.getLastPastEntries(1).isEmpty());
        // [END]
    }

    @Test
    public void testRunsToTheEndOnItsOwnThreadWithNoError() throws Exception {
        runOperation(new TidyUpOperation(ALL_ROWS, "date", "date", "yyyy-MM-dd"), project, 5000);

        assertNull(project.getProcessManager().getJsonExceptions());
        assertFalse(project.getProcessManager().hasPending());
    }

    // [START] Prices: each cell keeps its own currency; Duckling's results are copied from real replies (en_US)
    private Project createPriceProject() {
        fakeClient.setPriceResult("$12", "12", "$");
        fakeClient.setPriceResult("12.50 EUR", "12.5", "EUR");
        fakeClient.setPriceResult("12 riyal", "12", "riyal");
        fakeClient.setPriceResult("$1,234.00", "1234", "$");
        fakeClient.setResult("-$5", new DucklingEntity("amount-of-money", "5", null, "$5", "$"));
        return createProject(new String[] { "price" },
                new Serializable[][] { { "$12" }, { "12.50 EUR" }, { "12 riyal" }, { "$1,234.00" }, { "-$5" }, { "free" },
                        { "" }, { "$12" } });
    }

    @Test
    public void testTidiesPricesInTheChosenPresetAndUndoRestoresThem() throws Exception {
        project = createPriceProject();
        Project original = createPriceProject();
        Project formatted = createProject(new String[] { "price" },
                new Serializable[][] { { "$12.00" }, { "€12.50" }, { "SAR 12.00" }, { "$1,234.00" }, { "-$5" }, { "free" },
                        { "" }, { "$12.00" } });

        createProcess(new TidyUpOperation(ALL_ROWS, "price", "price", "$1,234.00")).run();

        assertNull(project.getProcessManager().getJsonExceptions());
        assertProjectEquals(project, formatted);
        List<HistoryEntry> entries = project.history.getLastPastEntries(2);
        assertEquals(entries.size(), 1);
        assertEquals(entries.get(0).description, "Tidy Up 4 cells in column price to format $1,234.00; 2 cells couldn't be changed");

        project.history.undoRedo(0);
        assertProjectEquals(project, original);
    }

    // [START] Tidy Up – Tuleen: currency conversion
    private static final TidyUpOptions TO_USD = new TidyUpOptions(false, "USD", null);

    @Test
    public void testConvertsPricesSavesTheRatesInHistoryAndUndoRestoresThem() throws Exception {
        project = createPriceProject();
        Project original = createPriceProject();
        // 12.50 EUR × 1.0866 = 13.58 USD and 12 SAR × 0.26667 = 3.20 USD; "-$5" and "free" stay unchanged
        Project converted = createProject(new String[] { "price" },
                new Serializable[][] { { "$12.00" }, { "$13.58" }, { "$3.20" }, { "$1,234.00" }, { "-$5" }, { "free" },
                        { "" }, { "$12.00" } });

        createProcess(new TidyUpOperation(ALL_ROWS, "price", "price", "$1,234.00", TO_USD)).run();

        assertNull(project.getProcessManager().getJsonExceptions());
        assertProjectEquals(project, converted);
        HistoryEntry entry = project.history.getLastPastEntries(1).get(0);
        // "-$5" and "free" can't be changed, so Kelvin's flagging flags their rows and counts them
        assertEquals(entry.description, "Tidy Up 4 cells in column price to format $1,234.00, converted to USD at "
                + "1 EUR = 1.0866 USD (2026-12-10), 1 SAR = 0.26667 USD (2026-12-10); 2 cells couldn't be changed");
        assertTrue(project.rows.get(4).flagged);
        assertTrue(project.rows.get(5).flagged);
        Map<String, ExchangeRate> saved = ((TidyUpOperation) entry.operation).getRates();
        assertEquals(saved.keySet(), Set.of("EUR", "SAR"));
        assertEquals(saved.get("EUR").rate().compareTo(new java.math.BigDecimal("1.0866")), 0);
        assertEquals(fakeRates.getRequests(), List.of("EUR>USD", "SAR>USD"));

        project.history.undoRedo(0);
        assertProjectEquals(project, original);
        assertFalse(project.rows.get(4).flagged);
    }

    @Test
    public void testConversionWhereEveryCellConvertsNamesOnlyTheRates() throws Exception {
        fakeClient.setPriceResult("12.50 EUR", "12.5", "EUR");
        fakeClient.setPriceResult("$12", "12", "$");
        project = createProject(new String[] { "price" }, new Serializable[][] { { "12.50 EUR" }, { "$12" } });

        createProcess(new TidyUpOperation(ALL_ROWS, "price", "price", "$1,234.00", TO_USD)).run();

        assertEquals(project.history.getLastPastEntries(1).get(0).description,
                "Tidy Up 2 cells in column price to format $1,234.00, converted to USD at 1 EUR = 1.0866 USD (2026-12-10)");
        assertFalse(project.rows.get(0).flagged);
    }

    @Test
    public void testSavedOperationConvertsWithItsSavedRates() throws Exception {
        project = createPriceProject();
        String json = "{\"op\":\"core/tidy-up\",\"engineConfig\":{\"mode\":\"row-based\",\"facets\":[]},"
                + "\"columnName\":\"price\",\"type\":\"price\",\"format\":\"$1,234.00\","
                + "\"options\":{\"dayFirst\":false,\"targetCurrency\":\"USD\"},"
                + "\"rates\":{\"EUR\":{\"rate\":2,\"date\":\"2026-01-02\"},"
                + "\"SAR\":{\"rate\":0.5,\"date\":\"2026-01-02\"}}}";

        createProcess(ParsingUtilities.mapper.readValue(json, TidyUpOperation.class)).run();

        assertEquals(project.rows.get(1).getCellValue(0), "$25.00");
        assertEquals(project.rows.get(2).getCellValue(0), "$6.00");
        assertTrue(fakeRates.getRequests().isEmpty());
    }

    @Test
    public void testRatesApiDownReportsItsOwnErrorAndChangesNothing() throws Exception {
        project = createPriceProject();
        fakeRates.setUnreachable(true);

        createProcess(new TidyUpOperation(ALL_ROWS, "price", "price", "$1,234.00", TO_USD)).run();

        assertEquals(project.getProcessManager().getJsonExceptions().get(0).message, "Couldn't reach rates API");
        assertEquals(project.rows.get(1).getCellValue(0), "12.50 EUR");
        assertTrue(project.history.getLastPastEntries(1).isEmpty());
    }

    @Test
    public void testNoConversionWithoutATargetCurrency() throws Exception {
        project = createPriceProject();

        createProcess(new TidyUpOperation(ALL_ROWS, "price", "price", "$1,234.00")).run();

        assertEquals(project.rows.get(1).getCellValue(0), "€12.50");
        assertTrue(fakeRates.getRequests().isEmpty());
        assertTrue(((TidyUpOperation) project.history.getLastPastEntries(1).get(0).operation).getRates().isEmpty());
    }

    @Test
    public void testValidateTargetCurrency() {
        new TidyUpOperation(ALL_ROWS, "price", "price", "$1,234.00", TO_USD).validate();
        assertThrows(IllegalArgumentException.class, () -> new TidyUpOperation(ALL_ROWS, "price", "price", "$1,234.00",
                new TidyUpOptions(false, "usd", null)).validate());
    }

    @Test
    public void testSerializationWithRates() throws Exception {
        String json = "{"
                + "\"op\":\"core/tidy-up\","
                + "\"description\":\"Tidy Up column price to format $1,234.00\","
                + "\"engineConfig\":{\"mode\":\"row-based\",\"facets\":[]},"
                + "\"columnName\":\"price\","
                + "\"type\":\"price\","
                + "\"format\":\"$1,234.00\","
                + "\"options\":{\"dayFirst\":false,\"targetCurrency\":\"USD\"},"
                + "\"rates\":{\"IRR\":{\"rate\":5.0336E-7,\"date\":\"2026-12-09\"}}"
                + "}";

        TidyUpOperation operation = ParsingUtilities.mapper.readValue(json, TidyUpOperation.class);

        assertEquals(operation.getRates().get("IRR").rate().compareTo(new java.math.BigDecimal("0.00000050336")), 0);
        TestUtils.isSerializedTo(operation, json);
    }
    // [END]

    @Test
    public void testPricesAreReadInUsEnglishEvenWhenDatesAreDayFirst() throws Exception {
        project = createPriceProject();

        createProcess(new TidyUpOperation(ALL_ROWS, "price", "price", "$1,234.00", new TidyUpOptions(true, null, null)))
                .run();

        assertEquals(project.rows.get(0).getCellValue(0), "$12.00");
        assertTrue(fakeClient.getRequests().stream().allMatch(request -> request.locale().equals("en_US")));
    }

    @Test
    public void testValidatePrices() {
        new TidyUpOperation(ALL_ROWS, "price", "price", "$1,234.00").validate();
        new TidyUpOperation(ALL_ROWS, "price", "price", "1.234,00 €").validate();
        assertThrows(IllegalArgumentException.class,
                () -> new TidyUpOperation(ALL_ROWS, "price", "date", "$1,234.00").validate());
        assertThrows(IllegalArgumentException.class,
                () -> new TidyUpOperation(ALL_ROWS, "price", "price", null).validate());
        assertThrows(IllegalArgumentException.class,
                () -> new TidyUpOperation(ALL_ROWS, "price", "temperature", "$1,234.00").validate());
    }
    // [END]

    // [START] Temperatures use captured replies and keep conversion inside the existing undoable operation
    private Project createTemperatureProject() {
        TidyUpTestSupport.addTemperatureResults(fakeClient);
        Project temperatures = createProject(new String[] { "temperature", "keep" },
                new Serializable[][] {
                        { "72°F", "yes" }, { "22 C", "no" }, { "hot", "yes" }, { "", "yes" },
                        { "72°F", "yes" }, { "22.2°C", "no" }, { null, "yes" }, { 42, "yes" }
                });
        temperatures.rows.get(0).flagged = true;
        temperatures.rows.get(2).flagged = true;
        return temperatures;
    }

    @Test
    public void testTemperatureConversionUndoRedoUsesStoredCellsAndPreservesFlags() throws Exception {
        project = createTemperatureProject();
        Project original = createTemperatureProject();
        Project formatted = createProject(new String[] { "temperature", "keep" },
                new Serializable[][] {
                        { "22.2°C", "yes" }, { "22.0°C", "no" }, { "hot", "yes" }, { "", "yes" },
                        { "22.2°C", "yes" }, { "22.2°C", "no" }, { null, "yes" }, { 42, "yes" }
                });
        List<Boolean> flags = project.rows.stream().map(row -> row.flagged).toList();
        createProcess(new TidyUpOperation(ALL_ROWS, "temperature", "temperature", "22.2°C",
                new TidyUpOptions(false, null, "C"))).run();

        assertNull(project.getProcessManager().getJsonExceptions());
        assertProjectEquals(project, formatted);
        assertEquals(project.rows.stream().map(row -> row.flagged).toList(),
                List.of(true, false, true, false, false, false, false, true));
        List<HistoryEntry> entries = project.history.getLastPastEntries(2);
        assertEquals(entries.size(), 1);
        assertEquals(entries.get(0).description, "Tidy Up 3 cells in column temperature to format 22.2°C; 2 cells couldn't be changed");
        long entryID = entries.get(0).id;
        int requestCount = fakeClient.getRequests().size();
        fakeClient.setFailure(new IOException("Duckling unavailable during undo/redo"));

        project.history.undoRedo(0);
        assertProjectEquals(project, original);
        assertEquals(project.rows.stream().map(row -> row.flagged).toList(), flags);
        project.history.undoRedo(entryID);
        assertProjectEquals(project, formatted);
        assertEquals(project.rows.stream().map(row -> row.flagged).toList(),
                List.of(true, false, true, false, false, false, false, true));
        assertEquals(fakeClient.getRequests().size(), requestCount);
    }

    @Test
    public void testTemperatureConversionOnlyChangesFilteredRows() throws Exception {
        project = createTemperatureProject();
        Project formatted = createProject(new String[] { "temperature", "keep" },
                new Serializable[][] {
                        { "72.0 degrees Fahrenheit", "yes" }, { "22 C", "no" }, { "hot", "yes" }, { "", "yes" },
                        { "72.0 degrees Fahrenheit", "yes" }, { "22.2°C", "no" }, { null, "yes" }, { 42, "yes" }
                });

        createProcess(new TidyUpOperation(KEEP_ROWS, "temperature", "temperature", "22.2 degrees Celsius",
                new TidyUpOptions(false, null, "F"))).run();

        assertProjectEquals(project, formatted);
        assertEquals(fakeClient.getRequests(), List.of(
                new FakeDucklingClient.Request("72°F", "en_US"), new FakeDucklingClient.Request("hot", "en_US")));
        assertEquals(project.history.getLastPastEntries(2).size(), 1);
    }

    @Test
    public void testTemperatureApplyDefaultsToKeepingEachUnitAndIgnoresDayFirst() throws Exception {
        project = createTemperatureProject();

        createProcess(new TidyUpOperation(ALL_ROWS, "temperature", "temperature", "22.2 °C",
                new TidyUpOptions(true, null, null))).run();

        assertEquals(project.rows.get(0).getCellValue(0), "72.0 °F");
        assertEquals(project.rows.get(1).getCellValue(0), "22.0 °C");
        assertTrue(fakeClient.getRequests().stream().allMatch(request -> request.locale().equals("en_US")));
    }

    @Test
    public void testAlreadyFormattedTemperatureKeepsCellFlagAndHistory() throws Exception {
        TidyUpTestSupport.addTemperatureResults(fakeClient);
        project = createProject(new String[] { "temperature" }, new Serializable[][] { { "22.2°C" } });
        Cell original = project.rows.get(0).getCell(0);
        project.rows.get(0).flagged = true;

        createProcess(new TidyUpOperation(ALL_ROWS, "temperature", "temperature", "22.2°C")).run();

        assertSame(project.rows.get(0).getCell(0), original);
        assertTrue(project.rows.get(0).flagged);
        assertTrue(project.history.getLastPastEntries(1).isEmpty());
    }

    @Test
    public void testValidateTemperaturePresetsAndTargetUnits() {
        for (String preset : TemperatureFormatter.TEMPERATURE_PRESETS) {
            new TidyUpOperation(ALL_ROWS, "temperature", "temperature", preset).validate();
        }
        assertThrows(IllegalArgumentException.class,
                () -> new TidyUpOperation(ALL_ROWS, "temperature", "temperature", "yyyy-MM-dd").validate());
        assertThrows(IllegalArgumentException.class,
                () -> new TidyUpOperation(ALL_ROWS, "temperature", "temperature", "22.2 °C",
                        new TidyUpOptions(false, null, "K")).validate());
    }

    @Test
    public void testTemperatureOptionsAreSerializedForReplay() throws Exception {
        String json = "{\"op\":\"core/tidy-up\","
                + "\"description\":\"Tidy Up column temperature to format 22.2°C\","
                + "\"engineConfig\":{\"mode\":\"row-based\",\"facets\":[]},"
                + "\"columnName\":\"temperature\",\"type\":\"temperature\",\"format\":\"22.2°C\","
                + "\"options\":{\"dayFirst\":false,\"targetUnit\":\"C\"}}";
        TidyUpOperation operation = new TidyUpOperation(ALL_ROWS, "temperature", "temperature", "22.2°C",
                new TidyUpOptions(false, null, "C"));

        TestUtils.isSerializedTo(operation, json);
        TidyUpOperation replay = ParsingUtilities.mapper.readValue(json, TidyUpOperation.class);
        replay.validate();
        assertEquals(replay.getOptions().getTargetUnit(), "C");
        TestUtils.isSerializedTo(replay, json);
    }
    // [END]

    @Test
    public void testValidate() {
        assertThrows(IllegalArgumentException.class,
                () -> new TidyUpOperation(ALL_ROWS, null, "date", "yyyy-MM-dd").validate());
        assertThrows(IllegalArgumentException.class,
                () -> new TidyUpOperation(ALL_ROWS, "date", "price", "yyyy-MM-dd").validate());
        assertThrows(IllegalArgumentException.class,
                () -> new TidyUpOperation(ALL_ROWS, "date", "date", "yyyy/dd/MM").validate());
        assertThrows(IllegalArgumentException.class,
                () -> new TidyUpOperation(ALL_ROWS, "date", "date", null).validate());
    }

    @Test
    public void testColumnDependenciesAndRename() {
        TidyUpOperation operation = new TidyUpOperation(ALL_ROWS, "date", "date", "yyyy-MM-dd");

        assertEquals(operation.getColumnDependencies().get(), Set.of("date"));
        assertEquals(operation.getColumnsDiff().get(), ColumnsDiff.modifySingleColumn("date"));
        assertEquals(((TidyUpOperation) operation.renameColumns(Map.of("date", "when"))).getColumnName(), "when");
    }

    @Test
    public void testSerialization() throws Exception {
        TidyUpOperation operation = new TidyUpOperation(ALL_ROWS, "date", "date", "MM/dd/yyyy");
        String json = "{"
                + "\"op\":\"core/tidy-up\","
                + "\"description\":\"Tidy Up column date to format MM/dd/yyyy\","
                + "\"engineConfig\":{\"mode\":\"row-based\",\"facets\":[]},"
                + "\"columnName\":\"date\","
                + "\"type\":\"date\","
                + "\"format\":\"MM/dd/yyyy\","
                + "\"options\":{\"dayFirst\":false}"
                + "}";

        // [START] Check the brief wording independently of the description implementation
        assertEquals(operation.getBriefDescription(null), "Tidy Up column date to format MM/dd/yyyy");
        TestUtils.isSerializedTo(operation, json);
        TestUtils.isSerializedTo(ParsingUtilities.mapper.readValue(json, TidyUpOperation.class), json);
        // [END]
    }

    // [START] Options chosen in the dialog are kept in history
    @Test
    public void testSerializationWithOptions() throws Exception {
        TidyUpOperation operation = new TidyUpOperation(ALL_ROWS, "date", "date", "MM/dd/yyyy",
                new TidyUpOptions(true, "USD", "C"));
        String json = "{"
                + "\"op\":\"core/tidy-up\","
                + "\"description\":\"Tidy Up column date to format MM/dd/yyyy\","
                + "\"engineConfig\":{\"mode\":\"row-based\",\"facets\":[]},"
                + "\"columnName\":\"date\","
                + "\"type\":\"date\","
                + "\"format\":\"MM/dd/yyyy\","
                + "\"options\":{\"dayFirst\":true,\"targetCurrency\":\"USD\",\"targetUnit\":\"C\"}"
                + "}";

        TestUtils.isSerializedTo(operation, json);
        TestUtils.isSerializedTo(ParsingUtilities.mapper.readValue(json, TidyUpOperation.class), json);
    }

    @Test
    public void testOperationSavedWithoutOptionsReadsDatesMonthFirst() throws Exception {
        String json = "{"
                + "\"op\":\"core/tidy-up\","
                + "\"engineConfig\":{\"mode\":\"row-based\",\"facets\":[]},"
                + "\"columnName\":\"date\","
                + "\"type\":\"date\","
                + "\"format\":\"MM/dd/yyyy\""
                + "}";

        TidyUpOperation operation = ParsingUtilities.mapper.readValue(json, TidyUpOperation.class);

        assertFalse(operation.getOptions().isDayFirst());
        assertNull(operation.getOptions().getTargetCurrency());
    }

    @Test
    public void testRenameKeepsOptions() {
        TidyUpOperation operation = new TidyUpOperation(ALL_ROWS, "date", "date", "yyyy-MM-dd",
                new TidyUpOptions(true, "USD", null));

        TidyUpOperation renamed = (TidyUpOperation) operation.renameColumns(Map.of("date", "when"));

        assertTrue(renamed.getOptions().isDayFirst());
        assertEquals(renamed.getOptions().getTargetCurrency(), "USD");
    }
    // [END]
}
