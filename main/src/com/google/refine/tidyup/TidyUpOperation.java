
package com.google.refine.tidyup;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonInclude.Include;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.apache.commons.lang.Validate;

import com.google.refine.browsing.Engine;
import com.google.refine.browsing.EngineConfig;
import com.google.refine.browsing.RowVisitor;
import com.google.refine.history.Change;
import com.google.refine.history.HistoryEntry;
import com.google.refine.model.AbstractOperation;
import com.google.refine.model.Cell;
import com.google.refine.model.Column;
import com.google.refine.model.ColumnsDiff;
import com.google.refine.model.Project;
import com.google.refine.model.Row;
import com.google.refine.model.changes.CellChange;
import com.google.refine.model.changes.MassCellChange;
import com.google.refine.model.changes.MassChange;
import com.google.refine.model.changes.RowFlagChange;
import com.google.refine.operations.EngineDependentOperation;
import com.google.refine.operations.OperationDescription;
import com.google.refine.process.LongRunningProcess;
import com.google.refine.process.Process;

/**
 * Rewrites every value in a column that Duckling can read into the format the user picked. Values Duckling can't read
 * are left unchanged and their rows are flagged.
 */
public class TidyUpOperation extends EngineDependentOperation {

    public static final String DATE_TYPE = "date";
    public static final String PRICE_TYPE = "price";
    public static final String TEMPERATURE_TYPE = "temperature";

    final protected String _columnName;
    final protected String _type;
    final protected String _format;
    final protected TidyUpOptions _options;
    // [START] Tidy Up – Tuleen: the exchange rates a currency conversion used, by source currency. Apply saves them in
    // the history entry's operation, so a re-run of the saved operation converts with the same rates
    final protected Map<String, ExchangeRate> _rates;
    // [END]

    // [START] Keep prepared changes and the per-cell unsuccessful count together until the whole run succeeds
    record PreparedChanges(List<CellChange> cellChanges, List<RowFlagChange> flagChanges, int unsuccessfulCellCount) {
    }
    // [END]

    public TidyUpOperation(EngineConfig engineConfig, String columnName, String type, String format) {
        this(engineConfig, columnName, type, format, TidyUpOptions.DEFAULT);
    }

    public TidyUpOperation(EngineConfig engineConfig, String columnName, String type, String format,
            TidyUpOptions options) {
        this(engineConfig, columnName, type, format, options, null);
    }

    @JsonCreator
    public TidyUpOperation(
            @JsonProperty("engineConfig") EngineConfig engineConfig,
            @JsonProperty("columnName") String columnName,
            @JsonProperty("type") String type,
            @JsonProperty("format") String format,
            @JsonProperty("options") TidyUpOptions options,
            @JsonProperty("rates") Map<String, ExchangeRate> rates) {
        super(engineConfig);
        _columnName = columnName;
        _type = type;
        _format = format;
        // Operations saved before options existed read dates month-first with no conversion
        _options = options == null ? TidyUpOptions.DEFAULT : options;
        _rates = rates == null ? Map.of() : new LinkedHashMap<>(rates);
    }

    @Override
    public void validate() {
        super.validate();
        Validate.notNull(_columnName, "Missing column name");
        validateTypeAndFormat(_type, _format);
        validateOptions(_type, _options);
        validateTargetCurrency(_type, _options);
    }

    // [START] Tidy Up – Tuleen: a price conversion needs an ISO 4217 code, such as "USD"
    static void validateTargetCurrency(String type, TidyUpOptions options) {
        String target = options.getTargetCurrency();
        if (PRICE_TYPE.equals(type) && target != null) {
            Validate.isTrue(target.matches("[A-Z]{3}"), "Unsupported currency: " + target);
        }
    }

    /**
     * @return the converter for a price column the user chose to convert, or null if there is nothing to convert
     */
    static PriceConverter converterFor(String type, TidyUpOptions options, Map<String, ExchangeRate> savedRates,
            RatesClient ratesClient) {
        if (!PRICE_TYPE.equals(type) || options.getTargetCurrency() == null) {
            return null;
        }
        return new PriceConverter(options.getTargetCurrency(), savedRates, ratesClient);
    }
    // [END]

    static void validateTypeAndFormat(String type, String format) {
        Validate.isTrue(DATE_TYPE.equals(type) || PRICE_TYPE.equals(type) || TEMPERATURE_TYPE.equals(type),
                "Unsupported type: " + type);
        boolean isPreset = switch (type) {
            case DATE_TYPE -> TidyUpFormatter.isDatePreset(format);
            case PRICE_TYPE -> PriceFormatter.isPricePreset(format);
            case TEMPERATURE_TYPE -> TemperatureFormatter.isTemperaturePreset(format);
            default -> false;
        };
        Validate.isTrue(isPreset, "Unsupported format: " + format);
    }

    // [START] Preview and Apply reject unsupported temperature conversion targets before any cell is processed
    static void validateOptions(String type, TidyUpOptions options) {
        if (TEMPERATURE_TYPE.equals(type)) {
            String unit = options.getTargetUnit();
            Validate.isTrue(unit == null || TemperatureFormatter.isTemperatureUnit(unit), "Unsupported target unit: " + unit);
        }
    }
    // [END]

    /**
     * Picks the formatter for the type. The operation and the preview both use this, so the preview always shows what
     * Apply writes. Call {@link #validateTypeAndFormat} and {@link #validateOptions} first.
     */
    static TidyUpFormatting.Formatter formatterFor(String type, String format, TidyUpOptions options,
            DucklingClient client) {
        return formatterFor(type, format, options, client, null);
    }

    /**
     * @param converter
     *            from {@link #converterFor}; null when not converting
     */
    static TidyUpFormatting.Formatter formatterFor(String type, String format, TidyUpOptions options,
            DucklingClient client, PriceConverter converter) {
        if (converter != null) {
            return text -> converter.convert(text, format, client);
        }
        if (PRICE_TYPE.equals(type)) {
            return text -> PriceFormatter.tidyUpPrice(text, format, options, client);
        }
        if (TEMPERATURE_TYPE.equals(type)) {
            return text -> TemperatureFormatter.tidyUpTemperature(text, format, options, client);
        }
        return text -> TidyUpFormatter.tidyUpDate(text, format, options, client);
    }

    @JsonProperty("columnName")
    public String getColumnName() {
        return _columnName;
    }

    @JsonProperty("type")
    public String getType() {
        return _type;
    }

    @JsonProperty("format")
    public String getFormat() {
        return _format;
    }

    @JsonProperty("options")
    public TidyUpOptions getOptions() {
        return _options;
    }

    @JsonProperty("rates")
    @JsonInclude(Include.NON_EMPTY)
    public Map<String, ExchangeRate> getRates() {
        return _rates;
    }

    // [START] Use the localized brief description for Tidy Up operations
    @Override
    protected String getBriefDescription(Project project) {
        return OperationDescription.cell_tidy_up_brief(_columnName, _format);
    }
    // [END]

    @Override
    public Optional<Set<String>> getColumnDependenciesWithoutEngine() {
        return Optional.of(Set.of(_columnName));
    }

    @Override
    public Optional<ColumnsDiff> getColumnsDiff() {
        return Optional.of(ColumnsDiff.modifySingleColumn(_columnName));
    }

    @Override
    public AbstractOperation renameColumns(Map<String, String> newColumnNames) {
        return new TidyUpOperation(
                getEngineConfig().renameColumnDependencies(newColumnNames),
                newColumnNames.getOrDefault(_columnName, _columnName),
                _type,
                _format,
                _options,
                _rates);
    }

    @Override
    public Process createProcess(Project project, Properties options) throws Exception {
        return new TidyUpProcess(project, createEngine(project), getBriefDescription(null));
    }

    public class TidyUpProcess extends LongRunningProcess implements Runnable {

        private final String _resultID = UUID.randomUUID().toString();
        final protected Project _project;
        final protected Engine _engine;
        // Null when the column isn't converted
        final protected PriceConverter _converter;

        public TidyUpProcess(Project project, Engine engine, String description) {
            super(description);
            _project = project;
            _engine = engine;
            _converter = converterFor(_type, _options, _rates, RatesClients.getRatesClient());
        }

        String getResultID() {
            return _resultID;
        }

        @Override
        protected Runnable getRunnable() {
            return this;
        }

        @Override
        public void run() {
            Column column = _project.columnModel.getColumnByName(_columnName);
            if (column == null) {
                _project.processManager.onFailedProcess(this, new Exception("No column named " + _columnName));
                return;
            }

            // [START] Report any error as a failed run, so the process always leaves the queue
            try {
                PreparedChanges prepared = prepareChanges(column, DucklingClients.getDucklingClient());

                if (!_canceled) {
                    HistoryEntry historyEntry = null;
                    // [START] Store cell edits and new row flags in one history entry; unchanged values/flags need none
                    if (!prepared.cellChanges().isEmpty() || !prepared.flagChanges().isEmpty()) {
                        List<Change> changes = new ArrayList<>();
                        if (!prepared.cellChanges().isEmpty()) {
                            changes.add(new MassCellChange(prepared.cellChanges(), _columnName, false));
                        }
                        changes.addAll(prepared.flagChanges());
                        String description = prepared.unsuccessfulCellCount() > 0
                                ? OperationDescription.cell_tidy_up_with_unsuccessful_desc(
                                        prepared.cellChanges().size(), _columnName, _format, prepared.unsuccessfulCellCount())
                                : OperationDescription.cell_tidy_up_desc(prepared.cellChanges().size(), _columnName, _format);
                        historyEntry = new HistoryEntry(
                                HistoryEntry.allocateID(),
                                _project,
                                describeConversion(description, prepared),
                                operationWithRates(),
                                new MassChange(changes, !prepared.cellChanges().isEmpty()));
                        _project.history.addEntry(historyEntry);
                    }
                    // [END]
                    // [START] Publish before leaving the queue so even a fast/no-history run has a completion result
                    TidyUpResults.INSTANCE.complete(_project.id, _resultID, prepared.unsuccessfulCellCount(), historyEntry);
                    // [END]
                    _project.processManager.onDoneProcess(this);
                }
            } catch (IOException e) {
                if (!_canceled) {
                    String message = e instanceof PriceConverter.RatesUnreachableException
                            ? RatesClients.COULD_NOT_REACH_RATES_API
                            : DucklingClients.COULD_NOT_REACH_API;
                    _project.processManager.onFailedProcess(this, new Exception(message, e));
                }
            } catch (Exception e) {
                if (!_canceled) {
                    _project.processManager.onFailedProcess(this, new Exception("Tidy Up failed: " + e.getMessage(), e));
                }
            }
            // [END]
        }

        /**
         * @throws IOException
         *             if the client is null or Duckling can't be reached
         */
        PreparedChanges prepareChanges(Column column, DucklingClient client) throws IOException {
            if (client == null) {
                throw new IOException("No Duckling client set");
            }
            int cellIndex = column.getCellIndex();

            // [START] Group the filtered rows by their value, so each distinct value is only worked out once
            Map<Object, List<Integer>> rowIndicesByValue = new LinkedHashMap<>();
            _engine.getAllFilteredRows().accept(_project, new RowVisitor() {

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
                    rowIndicesByValue.computeIfAbsent(row.getCellValue(cellIndex), v -> new ArrayList<>()).add(rowIndex);
                    return false;
                }
            });
            // [END]

            // [START] Prepare changes without editing rows; count every unsupported cell, including already-flagged
            // rows
            List<CellChange> cellChanges = new ArrayList<>();
            List<RowFlagChange> flagChanges = new ArrayList<>();
            int unsuccessfulCellCount = 0;
            TidyUpFormatting.Formatter formatter = formatterFor(_type, _format, _options, client, _converter);
            int done = 0;
            for (Map.Entry<Object, List<Integer>> entry : rowIndicesByValue.entrySet()) {
                if (_canceled) {
                    break;
                }
                Object value = entry.getKey();
                if (!TidyUpFormatting.isBlank(value)) {
                    String formatted = TidyUpFormatting.formatNonBlank(value, formatter);
                    if (formatted == null) {
                        unsuccessfulCellCount += entry.getValue().size();
                        for (int rowIndex : entry.getValue()) {
                            if (!_project.rows.get(rowIndex).flagged) {
                                flagChanges.add(new RowFlagChange(rowIndex, true));
                            }
                        }
                    } else if (!value.equals(formatted)) {
                        for (int rowIndex : entry.getValue()) {
                            Cell oldCell = _project.rows.get(rowIndex).getCell(cellIndex);
                            cellChanges.add(new CellChange(rowIndex, cellIndex, oldCell, new Cell(formatted, oldCell.recon)));
                        }
                    }
                }
                _progress = ++done * 100 / rowIndicesByValue.size();
            }
            return new PreparedChanges(cellChanges, flagChanges, unsuccessfulCellCount);
            // [END]
        }

        // [START] Tidy Up – Tuleen: name the rates in the history entry and save them with its operation. Without a
        // conversion, the description is Kelvin's unchanged
        private String describeConversion(String description, PreparedChanges prepared) {
            if (_converter == null || _converter.getRates().isEmpty()) {
                return description;
            }
            String rates = _converter.getRates().keySet().stream()
                    .map(_converter::describeRate)
                    .collect(Collectors.joining(", "));
            int cellCount = prepared.cellChanges().size();
            if (prepared.unsuccessfulCellCount() > 0) {
                return OperationDescription.cell_tidy_up_convert_with_unsuccessful_desc(cellCount, _columnName, _format,
                        _converter.getTargetCurrency(), rates, prepared.unsuccessfulCellCount());
            }
            return OperationDescription.cell_tidy_up_convert_desc(cellCount, _columnName, _format,
                    _converter.getTargetCurrency(), rates);
        }

        private TidyUpOperation operationWithRates() {
            if (_converter == null) {
                return TidyUpOperation.this;
            }
            return new TidyUpOperation(getEngineConfig(), _columnName, _type, _format, _options, _converter.getRates());
        }
        // [END]
    }
}
