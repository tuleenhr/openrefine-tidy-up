
package com.google.refine.tidyup;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.servlet.ServletException;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import com.google.refine.browsing.RowVisitor;
import com.google.refine.commands.Command;
import com.google.refine.model.Column;
import com.google.refine.model.Project;
import com.google.refine.model.Row;

/**
 * Shows what Tidy Up would do to the first rows of the user's current filter, without changing the project.
 */
public class TidyUpPreviewCommand extends Command {

    private static final int PREVIEW_ROW_COUNT = 10;

    @Override
    public void doGet(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        try {
            Project project = getProject(request);
            String columnName = request.getParameter("columnName");
            String type = request.getParameter("type");
            String format = request.getParameter("format");
            TidyUpOptions options = TidyUpOptions.fromRequest(request);

            Column column = project.columnModel.getColumnByName(columnName);
            if (column == null) {
                throw new IllegalArgumentException("No column named " + columnName);
            }
            TidyUpOperation.validateTypeAndFormat(type, format);
            TidyUpOperation.validateOptions(type, options);
            TidyUpOperation.validateTargetCurrency(type, options);

            // [START] Collect the row numbers and values of the first rows in the user's current filter
            int cellIndex = column.getCellIndex();
            List<Integer> rowIndices = new ArrayList<>();
            List<Object> values = new ArrayList<>();
            getEngine(request, project).getAllFilteredRows().accept(project, new RowVisitor() {

                @Override
                public void start(Project project) {
                    // nothing to do
                }

                @Override
                public void end(Project project) {
                    // nothing to do
                }

                @Override
                public boolean visit(Project project, int rowIndex, Row row) {
                    rowIndices.add(rowIndex);
                    values.add(row.getCellValue(cellIndex));
                    return values.size() >= PREVIEW_ROW_COUNT;
                }
            });
            // [END]

            // [START] Pair each row's value with what Tidy Up would write, using the same method as the operation and
            // asking Duckling only once for each distinct value
            DucklingClient client = DucklingClients.getDucklingClient();
            if (client == null) {
                respondJSON(response, Map.of("error", DucklingClients.COULD_NOT_REACH_API));
                return;
            }
            List<Map<String, Object>> previews = new ArrayList<>();
            Map<Object, String> afterByValue = new HashMap<>();
            PriceConverter converter = TidyUpOperation.converterFor(type, options, null, RatesClients.getRatesClient());
            TidyUpFormatting.Formatter formatter = TidyUpOperation.formatterFor(type, format, options, client, converter);
            for (int i = 0; i < values.size(); i++) {
                Object value = values.get(i);
                String before = value == null ? "" : value.toString();
                if (!afterByValue.containsKey(value)) {
                    try {
                        afterByValue.put(value, TidyUpFormatting.isBlank(value) ? null
                                : TidyUpFormatting.formatNonBlank(value, formatter));
                    } catch (IOException e) {
                        respondJSON(response, Map.of("error", e instanceof PriceConverter.RatesUnreachableException
                                ? RatesClients.COULD_NOT_REACH_RATES_API
                                : DucklingClients.COULD_NOT_REACH_API));
                        return;
                    }
                }
                String after = afterByValue.get(value);
                // Row numbers start at 1, like the row numbers in the data table
                previews.add(Map.of("row", rowIndices.get(i) + 1, "before", before, "after", after == null ? before : after));
            }
            // [END]

            // [START] Tidy Up – Tuleen: when converting, show the rate of the currency most rows here are in
            Map<String, Object> result = new HashMap<>();
            result.put("previews", previews);
            if (converter != null) {
                Map<String, Integer> rowsByCurrency = new LinkedHashMap<>();
                for (Object value : values) {
                    String currency = value == null ? null : converter.getCurrencyOf(value.toString());
                    if (currency != null) {
                        rowsByCurrency.merge(currency, 1, Integer::sum);
                    }
                }
                rowsByCurrency.entrySet().stream()
                        .max(Map.Entry.comparingByValue())
                        .ifPresent(most -> result.put("rate", converter.describeRate(most.getKey())));
            }
            respondJSON(response, result);
            // [END]
        } catch (Exception e) {
            respondException(response, e);
        }
    }
}
