
package com.google.refine.tidyup;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertTrue;

import java.util.List;

import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

public class TidyUpFormatterTests {

    // [START] Real Duckling replies (rasa/duckling:0.2.0.2-r4, en_US, 12/7/2026), including the matched text (body)
    static final DucklingEntity PAID_ON_MARCH_5_REPLY = new DucklingEntity("time", "2026-03-05T00:00:00.000-08:00", "day",
            "on Mar 5, 2026");
    private static final DucklingEntity DUE_MARCH_14_OR_LATER_REPLY = new DucklingEntity("time", "2026-03-14T00:00:00.000-07:00",
            "day", "3/14/2026");
    static final DucklingEntity YESTERDAY_REPLY = new DucklingEntity("time", "2026-12-06T00:00:00.000-08:00", "day",
            "yesterday");
    private static final DucklingEntity NEXT_FRIDAY_REPLY = new DucklingEntity("time", "2026-12-18T00:00:00.000-08:00", "day",
            "next Friday");
    static final DucklingEntity MAR_5_REPLY = new DucklingEntity("time", "2027-03-05T00:00:00.000-08:00", "day", "Mar 5");
    private static final DucklingEntity FOURTEEN_MAR_REPLY = new DucklingEntity("time", "2027-03-14T00:00:00.000-08:00", "day",
            "14 Mar");
    private static final DucklingEntity[] FEBRUARY_31_REPLY = {
            new DucklingEntity("number", "15.5", null, "31/02"),
            new DucklingEntity("time", "2026-02-01T00:00:00.000-08:00", "month", "02/2026") };
    static final DucklingEntity SLASHED_MARCH_14_REPLY = new DucklingEntity("time", "2026-03-14T00:00:00.000-07:00", "day",
            "3/14/2026");
    static final DucklingEntity WRITTEN_MARCH_14_REPLY = new DucklingEntity("time", "2026-03-14T00:00:00.000-07:00", "day",
            "March 14, 2026");
    private static final DucklingEntity TWO_DIGIT_YEAR_WITH_MONTH_NAME_REPLY = new DucklingEntity("time",
            "2026-03-14T00:00:00.000-07:00", "day", "March 14, 26");
    private static final DucklingEntity TWO_DIGIT_YEAR_REPLY = new DucklingEntity("time", "2026-03-05T00:00:00.000-08:00", "day",
            "03/05/26");
    private static final DucklingEntity[] DAY_FIRST_MARCH_14_IN_US_REPLY = {
            new DucklingEntity("number", "4.666666666666667", null, "14/03"),
            new DucklingEntity("time", "2026-03-01T00:00:00.000-08:00", "month", "03/2026") };
    private static final DucklingEntity MONTH_FIRST_MARCH_5_REPLY = new DucklingEntity("time",
            "2026-03-05T00:00:00.000-08:00", "day", "03/05/2026");
    // [END]

    // [START] Real Duckling replies (rasa/duckling:0.2.0.2-r4, en_GB, 12/9/2026), read day first
    static final DucklingEntity DAY_FIRST_MARCH_14_REPLY = new DucklingEntity("time", "2026-03-14T00:00:00.000-07:00",
            "day", "14/03/2026");
    static final DucklingEntity DAY_FIRST_MAY_3_REPLY = new DucklingEntity("time", "2026-05-03T00:00:00.000-07:00", "day",
            "03/05/2026");
    // [END]

    static final TidyUpOptions DAY_FIRST = new TidyUpOptions(true, null, null);

    @DataProvider(name = "values-left-unchanged")
    public Object[][] valuesLeftUnchanged() {
        return new Object[][] {
                // dates inside other text
                { "Paid on Mar 5, 2026", new DucklingEntity[] { PAID_ON_MARCH_5_REPLY } },
                { "Due 3/14/2026 or later", new DucklingEntity[] { DUE_MARCH_14_OR_LATER_REPLY } },
                // relative dates
                { "yesterday", new DucklingEntity[] { YESTERDAY_REPLY } },
                { "next Friday", new DucklingEntity[] { NEXT_FRIDAY_REPLY } },
                // dates without a year, which Duckling places in the next year
                { "Mar 5", new DucklingEntity[] { MAR_5_REPLY } },
                { "14 Mar", new DucklingEntity[] { FOURTEEN_MAR_REPLY } },
                // impossible dates, which Duckling reads as a number and a month
                { "31/02/2026", FEBRUARY_31_REPLY },
                // a day-first date in US mode, which Duckling reads as a number and a month
                { "14/03/2026", DAY_FIRST_MARCH_14_IN_US_REPLY },
                // a month name with a two-digit year has only two numbers, so it isn't read as having a year
                { "March 14, 26", new DucklingEntity[] { TWO_DIGIT_YEAR_WITH_MONTH_NAME_REPLY } },
                // a reply without the matched text, so it can't be shown to be the whole cell
                { "3/14/2026", new DucklingEntity[] { new DucklingEntity("time", "2026-03-14T00:00:00.000-07:00", "day") } },
        };
    }

    @Test(dataProvider = "values-left-unchanged")
    public void testTidyUpDateLeavesValueUnchanged(String value, DucklingEntity[] reply) throws Exception {
        FakeDucklingClient client = new FakeDucklingClient();
        client.setResult(value, reply);

        assertNull(TidyUpFormatter.tidyUpDate(value, "yyyy-MM-dd", client));
    }

    @DataProvider(name = "whole-cell-dates")
    public Object[][] wholeCellDates() {
        return new Object[][] {
                { "3/14/2026", SLASHED_MARCH_14_REPLY, "2026-03-14" },
                { "March 14, 2026", WRITTEN_MARCH_14_REPLY, "2026-03-14" },
                // spaces around the date; Duckling's reply is the same as for "3/14/2026"
                { " 3/14/2026 ", SLASHED_MARCH_14_REPLY, "2026-03-14" },
                // a two-digit year still counts as a year
                { "03/05/26", TWO_DIGIT_YEAR_REPLY, "2026-03-05" },
        };
    }

    @Test(dataProvider = "whole-cell-dates")
    public void testTidyUpDateWritesWholeCellDate(String value, DucklingEntity reply, String expected) throws Exception {
        FakeDucklingClient client = new FakeDucklingClient();
        client.setResult(value, reply);

        assertEquals(TidyUpFormatter.tidyUpDate(value, "yyyy-MM-dd", client), expected);
    }

    @Test
    public void testTidyUpDateAsksDucklingDayFirstWhenTheUserChoseIt() throws Exception {
        FakeDucklingClient client = new FakeDucklingClient();
        client.setResult("03/05/2026", DAY_FIRST_MAY_3_REPLY);

        assertEquals(TidyUpFormatter.tidyUpDate("03/05/2026", "yyyy-MM-dd", DAY_FIRST, client), "2026-05-03");
        assertEquals(client.getRequests(), List.of(new FakeDucklingClient.Request("03/05/2026", "en_GB")));
    }

    @Test
    public void testTidyUpDateAsksDucklingMonthFirstByDefault() throws Exception {
        FakeDucklingClient client = new FakeDucklingClient();
        client.setResult("03/05/2026", MONTH_FIRST_MARCH_5_REPLY);

        assertEquals(TidyUpFormatter.tidyUpDate("03/05/2026", "yyyy-MM-dd", TidyUpOptions.DEFAULT, client), "2026-03-05");
        assertEquals(client.getRequests(), List.of(new FakeDucklingClient.Request("03/05/2026", "en_US")));
    }

    @Test
    public void testFormatsEachPreset() {
        List<DucklingEntity> reply = List.of(SLASHED_MARCH_14_REPLY);

        assertEquals(TidyUpFormatter.formatDate("3/14/2026", reply, "yyyy-MM-dd"), "2026-03-14");
        assertEquals(TidyUpFormatter.formatDate("3/14/2026", reply, "MM/dd/yyyy"), "03/14/2026");
        assertEquals(TidyUpFormatter.formatDate("3/14/2026", reply, "dd/MM/yyyy"), "14/03/2026");
        assertEquals(TidyUpFormatter.formatDate("3/14/2026", reply, "MMMM d, yyyy"), "March 14, 2026");
        assertEquals(TidyUpFormatter.formatDate("3/14/2026", reply, "dd-MM-yyyy"), "14-03-2026");
        assertEquals(TidyUpFormatter.formatDate("3/14/2026", reply, "dd.MM.yyyy"), "14.03.2026");
    }

    @Test
    public void testKeepsDucklingsCalendarDateWhateverTheTimeZone() {
        DucklingEntity date = new DucklingEntity("time", "2026-03-14T00:00:00.000+05:00", "day", "3/14/2026");

        assertEquals(TidyUpFormatter.formatDate("3/14/2026", List.of(date), "yyyy-MM-dd"), "2026-03-14");
    }

    @Test
    public void testIgnoresOtherKindsOfValueFoundInTheSameText() {
        // Duckling reads "03-14-2026" as both a date and a phone number
        List<DucklingEntity> reply = List.of(
                new DucklingEntity("time", "2026-03-14T00:00:00.000-07:00", "day", "03-14-2026"),
                new DucklingEntity("phone-number", "03142026", null, "03-14-2026"));

        assertEquals(TidyUpFormatter.formatDate("03-14-2026", reply, "yyyy-MM-dd"), "2026-03-14");
    }

    @Test
    public void testLeavesValueWithTimePartUnchanged() {
        DucklingEntity dateAndTime = new DucklingEntity("time", "2026-03-14T10:30:00.000-07:00", "minute",
                "3/14/2026 10:30am");

        assertNull(TidyUpFormatter.formatDate("3/14/2026 10:30am", List.of(dateAndTime), "yyyy-MM-dd"));
    }

    @Test
    public void testLeavesMonthOnlyValueUnchanged() {
        DucklingEntity monthOnly = new DucklingEntity("time", "2026-03-01T00:00:00.000-08:00", "month", "March 2026");

        assertNull(TidyUpFormatter.formatDate("March 2026", List.of(monthOnly), "yyyy-MM-dd"));
    }

    @Test
    public void testLeavesValueWithNoDateUnchanged() {
        List<DucklingEntity> phoneNumber = List.of(
                new DucklingEntity("phone-number", "8585550101", null, "8585550101"),
                new DucklingEntity("number", "8585550101", null, "8585550101"));

        assertNull(TidyUpFormatter.formatDate("not a date", List.of(), "yyyy-MM-dd"));
        assertNull(TidyUpFormatter.formatDate("8585550101", phoneNumber, "yyyy-MM-dd"));
    }

    @Test
    public void testLeavesValueWithSeveralDatesUnchanged() {
        List<DucklingEntity> twoDates = List.of(SLASHED_MARCH_14_REPLY,
                new DucklingEntity("time", "2026-03-15T00:00:00.000-07:00", "day", "3/15/2026"));

        assertNull(TidyUpFormatter.formatDate("3/14/2026, 3/15/2026", twoDates, "yyyy-MM-dd"));
    }

    @Test
    public void testLeavesDateRangeUnchanged() {
        // Duckling gives a range as one "interval" value, with no single date or grain
        DucklingEntity range = new DucklingEntity("time", null, null, "3/14/2026 to 3/15/2026");

        assertNull(TidyUpFormatter.formatDate("3/14/2026 to 3/15/2026", List.of(range), "yyyy-MM-dd"));
    }

    @Test
    public void testLeavesFullDateWithNoValueUnchanged() {
        DucklingEntity noValue = new DucklingEntity("time", null, "day", "3/14/2026");

        assertNull(TidyUpFormatter.formatDate("3/14/2026", List.of(noValue), "yyyy-MM-dd"));
    }

    @Test
    public void testLeavesFullDateWithUnreadableValueUnchanged() {
        DucklingEntity unreadable = new DucklingEntity("time", "March 14, 2026", "day", "March 14, 2026");

        assertNull(TidyUpFormatter.formatDate("March 14, 2026", List.of(unreadable), "yyyy-MM-dd"));
    }

    @Test
    public void testTidyUpDateWritesReadableDateInTheChosenFormat() throws Exception {
        FakeDucklingClient client = new FakeDucklingClient();
        client.setResult("3/14/2026", SLASHED_MARCH_14_REPLY);

        assertEquals(TidyUpFormatter.tidyUpDate("3/14/2026", "MMMM d, yyyy", client), "March 14, 2026");
        assertEquals(client.getRequests(), List.of(new FakeDucklingClient.Request("3/14/2026", "en_US")));
    }

    @Test
    public void testTidyUpDateLeavesUnreadableValueUnchanged() throws Exception {
        assertNull(TidyUpFormatter.tidyUpDate("not a date", "yyyy-MM-dd", new FakeDucklingClient()));
    }

    @Test
    public void testTidyUpDateReturnsTextAlreadyInTheChosenFormat() throws Exception {
        FakeDucklingClient client = new FakeDucklingClient();
        client.setResult("2026-03-14",
                new DucklingEntity("time", "2026-03-14T00:00:00.000-07:00", "day", "2026-03-14"),
                new DucklingEntity("phone-number", "20260314", null, "2026-03-14"));

        assertEquals(TidyUpFormatter.tidyUpDate("2026-03-14", "yyyy-MM-dd", client), "2026-03-14");
    }

    // [START] Real Duckling replies (rasa/duckling:0.2.0.2-r4, 12/9/2026) to "05.03.2026": the toggle decides which
    // date it is
    private static final DucklingEntity DOTTED_MAY_3_REPLY = new DucklingEntity("time", "2026-05-03T00:00:00.000-07:00", "day",
            "05.03.2026");
    private static final DucklingEntity DOTTED_MARCH_5_REPLY = new DucklingEntity("time", "2026-03-05T00:00:00.000-08:00", "day",
            "05.03.2026");

    @Test
    public void testTheToggleDecidesWhichDateACellAlreadyInTheChosenPresetIs() throws Exception {
        FakeDucklingClient client = new FakeDucklingClient();
        client.setResult("05.03.2026", DOTTED_MAY_3_REPLY);
        FakeDucklingClient dayFirstClient = new FakeDucklingClient();
        dayFirstClient.setResult("05.03.2026", DOTTED_MARCH_5_REPLY);

        // Month first (the default), "05.03.2026" is May 3, so dd.MM.yyyy writes it as "03.05.2026"
        assertEquals(TidyUpFormatter.tidyUpDate("05.03.2026", "dd.MM.yyyy", TidyUpOptions.DEFAULT, client), "03.05.2026");
        // Day first, it is March 5, which dd.MM.yyyy already writes as "05.03.2026"
        assertEquals(TidyUpFormatter.tidyUpDate("05.03.2026", "dd.MM.yyyy", DAY_FIRST, dayFirstClient), "05.03.2026");
        // Day first, a cell in a month-first preset's form is a real conversion
        assertEquals(TidyUpFormatter.tidyUpDate("05.03.2026", "MM/dd/yyyy", DAY_FIRST, dayFirstClient), "03/05/2026");
    }
    // [END]

    @Test
    public void testIsDatePreset() {
        for (String preset : TidyUpFormatter.DATE_PRESETS) {
            assertTrue(TidyUpFormatter.isDatePreset(preset));
        }
        assertTrue(TidyUpFormatter.isDatePreset("dd-MM-yyyy"));
        assertTrue(TidyUpFormatter.isDatePreset("dd.MM.yyyy"));
        assertFalse(TidyUpFormatter.isDatePreset("yyyy/dd/MM"));
        assertFalse(TidyUpFormatter.isDatePreset(null));
    }
}
