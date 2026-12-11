
package com.google.refine.tidyup;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Random;

import javax.servlet.ServletException;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import com.google.refine.commands.Command;
import com.google.refine.model.Column;
import com.google.refine.model.Project;

/**
 * Tells the Tidy Up dialog what type of data a column holds and, for a supported type, which formats it can be changed
 * to. Reads a random sample of the user's filtered rows and doesn't change the project.
 */
public class TidyUpDetectCommand extends Command {

    private static final String TYPE_ERROR = "error";

    @Override
    public void doGet(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        try {
            Project project = getProject(request);
            String columnName = request.getParameter("columnName");

            Column column = project.columnModel.getColumnByName(columnName);
            if (column == null) {
                throw new IllegalArgumentException("No column named " + columnName);
            }

            DucklingClient client = DucklingClients.getDucklingClient();
            if (client == null) {
                respondCouldNotReachApi(response);
                return;
            }

            // [START] Detect the column's type from a random sample of its filtered cells
            List<String> sample = TidyUpDetector.sampleCells(project, getEngine(request, project), column.getCellIndex(),
                    new Random());
            String type;
            try {
                type = TidyUpDetector.detectType(sample, TidyUpOptions.fromRequest(request), client);
            } catch (IOException e) {
                respondCouldNotReachApi(response);
                return;
            }
            // [END]

            if (TidyUpDetector.TYPE_DATE.equals(type)) {
                respondJSON(response, Map.of("type", type, "presets", TidyUpFormatter.DATE_PRESETS));
            } else if (TidyUpDetector.TYPE_TEMPERATURE.equals(type)) {
                respondJSON(response, Map.of("type", type, "presets", TemperatureFormatter.TEMPERATURE_PRESETS));
            } else if (TidyUpDetector.TYPE_PRICE.equals(type)) {
                respondJSON(response, Map.of("type", type, "presets", PriceFormatter.PRICE_PRESETS));
            } else {
                respondJSON(response, Map.of("type", TidyUpDetector.TYPE_UNSUPPORTED));
            }
        } catch (Exception e) {
            respondException(response, e);
        }
    }

    private void respondCouldNotReachApi(HttpServletResponse response) throws IOException {
        respondJSON(response, Map.of("type", TYPE_ERROR, "message", DucklingClients.COULD_NOT_REACH_API));
    }
}
