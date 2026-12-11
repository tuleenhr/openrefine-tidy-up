
package com.google.refine.tidyup;

import java.io.IOException;
import java.util.List;

/**
 * Sends text to Duckling and returns the values it found, or an empty list if it found none.
 */
public interface DucklingClient {

    /**
     * @throws IOException
     *             if Duckling can't be reached or its reply can't be read
     */
    List<DucklingEntity> parse(String text, String locale) throws IOException;
}
