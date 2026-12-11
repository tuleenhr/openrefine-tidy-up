
package com.google.refine.tidyup;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertSame;
import static org.testng.Assert.assertThrows;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.expectThrows;

import java.io.IOException;

import org.testng.annotations.Test;

public class TidyUpFormattingTests {

    // [START] Verify the shared input and result contract independently of any particular data type
    @Test
    public void testRecognizesBlankValuesWithoutTreatingNonTextAsBlank() {
        for (Object value : new Object[] { null, "", " ", "\t\r\n" }) {
            assertTrue(TidyUpFormatting.isBlank(value));
        }
        for (Object value : new Object[] { "n/a", " 72 F ", 0, false }) {
            assertFalse(TidyUpFormatting.isBlank(value));
        }
    }

    @Test
    public void testPassesOriginalTextToTheFormatter() throws Exception {
        String result = TidyUpFormatting.formatNonBlank(" original text ", value -> {
            assertEquals(value, " original text ");
            return "formatted text";
        });

        assertEquals(result, "formatted text");
    }

    @Test
    public void testSuccessfulNoOpReturnsTheOriginalText() throws Exception {
        assertEquals(TidyUpFormatting.formatNonBlank("already formatted", value -> value), "already formatted");
    }

    @Test
    public void testUnsupportedTextReturnsNull() throws Exception {
        assertNull(TidyUpFormatting.formatNonBlank("unsupported", value -> null));
    }

    @Test
    public void testDoesNotStringifyNonTextValues() throws Exception {
        for (Object value : new Object[] { 72, 0, false }) {
            assertNull(TidyUpFormatting.formatNonBlank(value, text -> {
                throw new AssertionError("Non-text input must not reach the formatter");
            }));
        }
    }

    @Test
    public void testRequiresCallersToSkipBlanksBeforeFormatting() {
        for (Object value : new Object[] { null, "", " \t " }) {
            assertThrows(IllegalArgumentException.class, () -> TidyUpFormatting.formatNonBlank(value, text -> {
                throw new AssertionError("Blank input must not reach the formatter");
            }));
        }
    }

    @Test
    public void testServiceFailurePropagatesInsteadOfBecomingNull() {
        IOException failure = new IOException("Service unavailable");

        IOException actual = expectThrows(IOException.class,
                () -> TidyUpFormatting.formatNonBlank("input", value -> {
                    throw failure;
                }));

        assertSame(actual, failure);
    }
    // [END]
}
