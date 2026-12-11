
package com.google.refine.tidyup;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertTrue;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import com.google.common.base.Ticker;
import org.testng.annotations.Test;

public class TidyUpResultsTests {

    @Test
    public void testExpiryWithoutWaiting() {
        AtomicLong nanos = new AtomicLong();
        TidyUpResults results = new TidyUpResults(new Ticker() {

            @Override
            public long read() {
                return nanos.get();
            }
        });
        results.complete(1, "first", 2, null);
        nanos.set(TimeUnit.MINUTES.toNanos(9));
        assertEquals(results.get(1, "first").unsuccessfulCellCount(), 2);

        results.complete(1, "second", 3, null);
        nanos.set(TimeUnit.MINUTES.toNanos(10));
        assertNull(results.get(1, "first"), "Reading a result must not extend its lifetime");
        assertNotNull(results.get(1, "second"));
    }

    @Test
    public void testUnretrievedResultsStayBounded() {
        TidyUpResults results = new TidyUpResults(Ticker.systemTicker());
        for (int i = 0; i < 2050; i++) {
            results.complete(1, Integer.toString(i), i, null);
        }
        int retained = 0;
        for (int i = 0; i < 2050; i++) {
            if (results.get(1, Integer.toString(i)) != null) {
                retained++;
            }
        }
        assertTrue(retained > 0 && retained <= 2048);
    }
}
