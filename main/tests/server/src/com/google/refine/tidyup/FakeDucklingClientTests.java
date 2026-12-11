
package com.google.refine.tidyup;

import static org.testng.Assert.assertEquals;

import java.util.List;

import org.testng.annotations.Test;

public class FakeDucklingClientTests {

    // Real Duckling (en_US) replies to "3/14/2026" with body "3/14/2026"
    @Test
    public void dateResultMatchesTheWholeText() throws Exception {
        FakeDucklingClient fake = new FakeDucklingClient();
        fake.setDateResult("3/14/2026", "2026-03-14T00:00:00.000-07:00");

        List<DucklingEntity> entities = fake.parse("3/14/2026", "en_US");

        assertEquals(entities.size(), 1);
        assertEquals(entities.get(0).getDim(), "time");
        assertEquals(entities.get(0).getGrain(), "day");
        assertEquals(entities.get(0).getBody(), "3/14/2026");
    }

    // Real Duckling (en_US) replies to " 3/14/2026 " with body "3/14/2026": the spaces aren't part of the match
    @Test
    public void dateResultBodyLeavesOutSurroundingSpaces() throws Exception {
        FakeDucklingClient fake = new FakeDucklingClient();
        fake.setDateResult("  3/14/2026  ", "2026-03-14T00:00:00.000-07:00");

        assertEquals(fake.parse("  3/14/2026  ", "en_US").get(0).getBody(), "3/14/2026");
    }
}
