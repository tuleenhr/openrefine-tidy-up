
package com.google.refine.tidyup;

import java.util.concurrent.TimeUnit;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonInclude.Include;
import com.google.common.base.Ticker;
import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;

import com.google.refine.history.HistoryEntry;

/**
 * Short-lived completion summaries, available even when a successful run creates no history entry.
 */
final class TidyUpResults {

    static final TidyUpResults INSTANCE = new TidyUpResults(Ticker.systemTicker());

    private record Key(long projectID, String resultID) {
    }

    record UndoEntry(long id, String description) {
    }

    @JsonInclude(Include.NON_NULL)
    record Result(String status, int unsuccessfulCellCount, UndoEntry historyEntry) {
    }

    private final Cache<Key, Result> _results;

    TidyUpResults(Ticker ticker) {
        // [START] Use the existing URL-fetch cache's size/expiry policy; summaries never retain project or cell objects
        _results = CacheBuilder.newBuilder()
                .maximumSize(2048)
                .expireAfterWrite(10, TimeUnit.MINUTES)
                .ticker(ticker)
                .build();
        // [END]
    }

    void complete(long projectID, String resultID, int unsuccessfulCellCount, HistoryEntry historyEntry) {
        UndoEntry undoEntry = historyEntry == null ? null : new UndoEntry(historyEntry.id, historyEntry.description);
        _results.put(new Key(projectID, resultID), new Result("done", unsuccessfulCellCount, undoEntry));
    }

    Result get(long projectID, String resultID) {
        return _results.getIfPresent(new Key(projectID, resultID));
    }
}
