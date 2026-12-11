
package com.google.refine.tidyup;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertThrows;
import static org.testng.Assert.assertTrue;

import java.io.IOException;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import com.google.refine.RefineTest;
import com.google.refine.browsing.Engine;
import com.google.refine.browsing.EngineConfig;
import com.google.refine.model.Project;

public class TidyUpDetectorTests extends RefineTest {

    private FakeDucklingClient fake;

    @BeforeMethod
    public void setUp() {
        fake = new FakeDucklingClient();
    }

    // [START] Sampling

    @Test
    public void testSampleSkipsBlankAndNonTextCells() {
        Project project = createProject(new String[] { "date" },
                new Serializable[][] {
                        { "3/14/2026" },
                        { "" },
                        { "   " },
                        { null },
                        { 42 },
                });

        List<String> sample = TidyUpDetector.sampleCells(project, new Engine(project), 0, new Random(1));

        assertEquals(sample, List.of("3/14/2026"));
    }

    @Test
    public void testSampleHasAtMostTwentyDistinctCellsFromTheColumn() {
        Serializable[][] grid = new Serializable[30][];
        Set<String> columnValues = new HashSet<>();
        for (int i = 0; i < 30; i++) {
            grid[i] = new Serializable[] { "value " + i };
            columnValues.add("value " + i);
        }
        Project project = createProject(new String[] { "date" }, grid);

        List<String> sample = TidyUpDetector.sampleCells(project, new Engine(project), 0, new Random(1));

        assertEquals(sample.size(), 20);
        assertEquals(new HashSet<>(sample).size(), 20);
        assertTrue(columnValues.containsAll(sample));
    }

    @Test
    public void testSampleIsNotJustTheFirstRows() {
        Serializable[][] grid = new Serializable[30][];
        List<String> firstTwenty = new ArrayList<>();
        for (int i = 0; i < 30; i++) {
            grid[i] = new Serializable[] { "value " + i };
            if (i < 20) {
                firstTwenty.add("value " + i);
            }
        }
        Project project = createProject(new String[] { "date" }, grid);

        List<String> sample = TidyUpDetector.sampleCells(project, new Engine(project), 0, new Random(1));

        assertTrue(!new HashSet<>(firstTwenty).equals(new HashSet<>(sample)));
    }

    @Test
    public void testSampleOnlyUsesFilteredRows() {
        Project project = createProject(new String[] { "date", "keep" },
                new Serializable[][] {
                        { "3/14/2026", "yes" },
                        { "not a date", "no" },
                        { "March 14, 2026", "yes" },
                        { "also not a date", "no" },
                });
        Engine engine = new Engine(project);
        engine.initializeFromConfig(EngineConfig.deserialize("{\"mode\":\"row-based\",\"facets\":[{\"type\":\"text\","
                + "\"name\":\"keep\",\"columnName\":\"keep\",\"query\":\"yes\",\"mode\":\"text\","
                + "\"caseSensitive\":false,\"invert\":false}]}"));

        List<String> sample = TidyUpDetector.sampleCells(project, engine, 0, new Random(1));

        assertEquals(new HashSet<>(sample), Set.of("3/14/2026", "March 14, 2026"));
    }

    // [END]

    // [START] Type detection

    @Test
    public void testExactlyEightyPercentFullDatesIsDate() throws IOException {
        List<String> sample = sampleWithDates(16, 20);

        assertEquals(TidyUpDetector.detectType(sample, fake), TidyUpDetector.TYPE_DATE);
    }

    @Test
    public void testBelowEightyPercentFullDatesIsUnsupported() throws IOException {
        List<String> sample = sampleWithDates(15, 20);

        assertEquals(TidyUpDetector.detectType(sample, fake), TidyUpDetector.TYPE_UNSUPPORTED);
    }

    @Test
    public void testEightyPercentOfSmallerSampleIsDate() throws IOException {
        assertEquals(TidyUpDetector.detectType(sampleWithDates(4, 5), fake), TidyUpDetector.TYPE_DATE);
    }

    @Test
    public void testBelowEightyPercentOfSmallerSampleIsUnsupported() throws IOException {
        assertEquals(TidyUpDetector.detectType(sampleWithDates(3, 5), fake), TidyUpDetector.TYPE_UNSUPPORTED);
    }

    @Test
    public void testMonthOnlyValuesAreNotFullDates() throws IOException {
        List<String> sample = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            String text = "March " + (2000 + i);
            fake.setResult(text, new DucklingEntity("time", (2000 + i) + "-03-01T00:00:00.000-08:00", "month"));
            sample.add(text);
        }

        assertEquals(TidyUpDetector.detectType(sample, fake), TidyUpDetector.TYPE_UNSUPPORTED);
    }

    @Test
    public void testDatesTidyUpWouldLeaveUnchangedDoNotCountAsDates() throws IOException {
        // Real Duckling (en_US): a day-grain date for each, but Tidy Up leaves all but the last unchanged
        fake.setResult("Paid on Mar 5, 2026",
                new DucklingEntity("time", "2026-03-05T00:00:00.000-08:00", "day", "on Mar 5, 2026"));
        fake.setResult("yesterday", new DucklingEntity("time", "2026-12-08T00:00:00.000-08:00", "day", "yesterday"));
        fake.setResult("next Friday",
                new DucklingEntity("time", "2026-12-18T00:00:00.000-08:00", "day", "next Friday"));
        fake.setResult("Mar 5", new DucklingEntity("time", "2027-03-05T00:00:00.000-08:00", "day", "Mar 5"));
        fake.setDateResult("3/14/2026", "2026-03-14T00:00:00.000-07:00");

        List<String> sample = List.of("Paid on Mar 5, 2026", "yesterday", "next Friday", "Mar 5", "3/14/2026");

        assertEquals(TidyUpDetector.detectType(sample, fake), TidyUpDetector.TYPE_UNSUPPORTED);
    }

    @Test
    public void testEmptySampleIsUnsupported() throws IOException {
        assertEquals(TidyUpDetector.detectType(List.of(), fake), TidyUpDetector.TYPE_UNSUPPORTED);
        assertTrue(fake.getRequests().isEmpty());
    }

    @Test
    public void testEachSampledCellIsSentInEnUs() throws IOException {
        List<String> sample = sampleWithDates(2, 3);

        TidyUpDetector.detectType(sample, fake);

        List<FakeDucklingClient.Request> expected = new ArrayList<>();
        for (String text : sample) {
            expected.add(new FakeDucklingClient.Request(text, "en_US"));
        }
        assertEquals(fake.getRequests(), expected);
    }

    @Test
    public void testDayFirstSendsEachSampledCellInEnGb() throws IOException {
        List<String> sample = sampleWithDates(2, 3);

        TidyUpDetector.detectType(sample, new TidyUpOptions(true, null, null), fake);

        List<FakeDucklingClient.Request> expected = new ArrayList<>();
        for (String text : sample) {
            expected.add(new FakeDucklingClient.Request(text, "en_GB"));
        }
        assertEquals(fake.getRequests(), expected);
    }

    @Test
    public void testExactlyEightyPercentPricesIsPrice() throws IOException {
        assertEquals(TidyUpDetector.detectType(sampleWithPrices(16, 20), fake), TidyUpDetector.TYPE_PRICE);
    }

    @Test
    public void testBelowEightyPercentPricesIsUnsupported() throws IOException {
        assertEquals(TidyUpDetector.detectType(sampleWithPrices(15, 20), fake), TidyUpDetector.TYPE_UNSUPPORTED);
    }

    @Test
    public void testMoneyTidyUpCannotChangeDoesNotCountAsPrices() throws IOException {
        // Real Duckling (en_US): it reads all of these as money, but each would be left unchanged
        fake.setResult("-$5", new DucklingEntity("amount-of-money", "5", null, "$5", "$"));
        fake.setResult("($5.00)", new DucklingEntity("amount-of-money", "5", null, "$5.00", "$"));
        fake.setResult("10 bucks", new DucklingEntity("amount-of-money", "10", null, "10 bucks", "unknown"));
        fake.setResult("under $20", new DucklingEntity("amount-of-money", null, null, "under $20", null));
        fake.setPriceResult("$12", "12", "$");

        assertEquals(TidyUpDetector.detectType(List.of("-$5", "($5.00)", "10 bucks", "under $20", "$12"), fake),
                TidyUpDetector.TYPE_UNSUPPORTED);
    }

    @Test
    public void testDayFirstStillFindsPricesWithOneRequestPerCell() throws IOException {
        // Real Duckling reads prices the same in en_GB as in en_US, so detection reuses the day-first reply
        List<String> sample = sampleWithPrices(5, 5);

        assertEquals(TidyUpDetector.detectType(sample, new TidyUpOptions(true, null, null), fake),
                TidyUpDetector.TYPE_PRICE);
        assertEquals(fake.getRequests().size(), 5);
    }

    @Test
    public void testDucklingFailureIsPassedOn() {
        fake.setFailure(new IOException("Couldn't reach API"));

        assertThrows(IOException.class, () -> TidyUpDetector.detectType(List.of("3/14/2026"), fake));
    }

    // [END]

    // [START] Temperatures use real whole-cell replies and take precedence over ambiguous prices
    @Test
    public void testExactlyEightyPercentTemperaturesIsTemperature() throws IOException {
        TidyUpTestSupport.addTemperatureResults(fake);

        assertEquals(TidyUpDetector.detectType(List.of("72°F", "22 C", "22.2°C", "72°F", "hot"), fake), "temperature");
    }

    @Test
    public void testBelowEightyPercentTemperaturesIsUnsupported() throws IOException {
        TidyUpTestSupport.addTemperatureResults(fake);

        assertEquals(TidyUpDetector.detectType(List.of("72°F", "22 C", "22.2°C", "hot", "hot"), fake), "unsupported");
    }

    @Test
    public void testTemperatureWinsWhenDucklingAlsoReadsCents() throws IOException {
        TidyUpTestSupport.addTemperatureResults(fake);

        assertEquals(TidyUpDetector.detectType(List.of("22 C", "22 C"), fake), "temperature");
    }

    @Test
    public void testDayFirstStillDetectsTemperaturesWithOneRequestPerCell() throws IOException {
        TidyUpTestSupport.addTemperatureResults(fake);

        assertEquals(TidyUpDetector.detectType(List.of("72°F", "22 C", "22.2°C"),
                new TidyUpOptions(true, null, null), fake), "temperature");
        assertEquals(fake.getRequests(), List.of(
                new FakeDucklingClient.Request("72°F", "en_GB"),
                new FakeDucklingClient.Request("22 C", "en_GB"),
                new FakeDucklingClient.Request("22.2°C", "en_GB")));
    }

    @Test
    public void testRangesAndUnitlessDegreesDoNotCountAsTemperatures() throws IOException {
        TidyUpTestSupport.addTemperatureResults(fake);

        assertEquals(TidyUpDetector.detectType(List.of("72 degrees", "20-25°C", "72 degrees", "20-25°C", "72°F"), fake),
                "unsupported");
    }
    // [END]

    /**
     * Builds a sample of {@code size} texts where the first {@code dates} are set up in the fake as full dates and the
     * rest are not read as anything.
     */
    private List<String> sampleWithDates(int dates, int size) {
        List<String> sample = new ArrayList<>();
        for (int i = 0; i < size; i++) {
            if (i < dates) {
                // A whole date with a year, as Tidy Up only counts dates it could rewrite
                String text = "3/" + (i + 1) + "/2026";
                fake.setDateResult(text, "2026-03-" + String.format("%02d", i + 1) + "T00:00:00.000-07:00");
                sample.add(text);
            } else {
                sample.add("cell " + i);
            }
        }
        return sample;
    }

    /**
     * Builds a sample of {@code size} texts where the first {@code prices} are real Duckling (en_US) price replies and
     * the rest are not read as anything.
     */
    private List<String> sampleWithPrices(int prices, int size) {
        String[][] replies = {
                { "$12", "12", "$" },
                { "12.50 EUR", "12.5", "EUR" },
                { "£5", "5", "£" },
                { "12 riyal", "12", "riyal" },
                { "¥1000", "1000", "JPY" },
        };
        List<String> sample = new ArrayList<>();
        for (int i = 0; i < size; i++) {
            if (i < prices) {
                String[] reply = replies[i % replies.length];
                // A different text for each cell, so each one is sent to the fake
                String text = reply[0] + " ".repeat(i / replies.length);
                fake.setPriceResult(text, reply[1], reply[2]);
                sample.add(text);
            } else {
                sample.add("cell " + i);
            }
        }
        return sample;
    }
}
