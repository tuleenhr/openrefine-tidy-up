
package com.google.refine.tidyup;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertTrue;

import javax.servlet.http.HttpServletRequest;

import org.testng.annotations.Test;

import com.google.refine.util.ParsingUtilities;
import com.google.refine.util.TestUtils;

public class TidyUpOptionsTests {

    @Test
    public void testDefaultReadsDatesMonthFirstWithNoConversion() {
        assertFalse(TidyUpOptions.DEFAULT.isDayFirst());
        assertEquals(TidyUpOptions.DEFAULT.locale(), "en_US");
        assertNull(TidyUpOptions.DEFAULT.getTargetCurrency());
        assertNull(TidyUpOptions.DEFAULT.getTargetUnit());
    }

    @Test
    public void testDayFirstReadsDatesInBritishLocale() {
        assertEquals(new TidyUpOptions(true, null, null).locale(), "en_GB");
    }

    @Test
    public void testFromRequestReadsEachValue() {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getParameter("dayFirst")).thenReturn("true");
        when(request.getParameter("targetCurrency")).thenReturn("USD");
        when(request.getParameter("targetUnit")).thenReturn("C");

        TidyUpOptions options = TidyUpOptions.fromRequest(request);

        assertTrue(options.isDayFirst());
        assertEquals(options.getTargetCurrency(), "USD");
        assertEquals(options.getTargetUnit(), "C");
    }

    @Test
    public void testFromRequestWithMissingOrEmptyValuesIsTheDefault() {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getParameter("targetCurrency")).thenReturn("");

        TidyUpOptions options = TidyUpOptions.fromRequest(request);

        assertFalse(options.isDayFirst());
        assertNull(options.getTargetCurrency());
        assertNull(options.getTargetUnit());
    }

    @Test
    public void testSerialization() throws Exception {
        TestUtils.isSerializedTo(new TidyUpOptions(true, "USD", "C"),
                "{\"dayFirst\":true,\"targetCurrency\":\"USD\",\"targetUnit\":\"C\"}");
        TestUtils.isSerializedTo(TidyUpOptions.DEFAULT, "{\"dayFirst\":false}");

        TidyUpOptions read = ParsingUtilities.mapper.readValue("{\"dayFirst\":true}", TidyUpOptions.class);
        assertTrue(read.isDayFirst());
        assertNull(read.getTargetCurrency());
    }
}
