package storage;

import model.ColumnDefinition;
import model.SelectCondition;
import model.TableSchema;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

// Coordinates database operations; TableFileStorage owns the table file format. 
//This file handles database operations and uses the TableFileStorage class to manage the table file format and perform low-level file operations
//DatabaseEngine class provides methods for operations and finding primary key offsets. also includes helper methods for resolving selected columns, projecting rows, and validating identifiers to be utilized

public class DatabaseEngine {
    private final Path dataRoot = Paths.get("data");
    private final TableFileStorage tableStorage = new TableFileStorage();
    private Path currentDatabase;

    public void createDatabase(String name) throws IOException {
        Files.createDirectories(databasePath(name));
    }

    public void useDatabase(String name) throws IOException {
        Path directory = databasePath(name);
        if (!Files.isDirectory(directory)) {
            throw new IllegalStateException("Database does not exist: " + name);
        }
        currentDatabase = directory;
    }

    //CREATE TABLE=======================================
    public void createTable(TableSchema schema) throws IOException {
        requireDatabase();
        tableStorage.validateSchema(schema);

        Path tableFile = tablePath(schema.name);
        Path indexFile = indexPath(schema.name);
        if (Files.exists(tableFile) || Files.exists(indexFile)) {
            throw new IllegalStateException("Table already exists: " + schema.name);
        }

        try {
            try (RandomAccessFile table = new RandomAccessFile(tableFile.toFile(), "rw")) {
                tableStorage.writeHeader(table, schema);
            }
            new BinarySearchTreeIndex(indexKeyType(schema)).save(indexFile);
        } catch (IOException | RuntimeException e) {
            Files.deleteIfExists(tableFile);
            Files.deleteIfExists(indexFile);
            throw e;
        }
    }

    //DESCRIBE========================================
    public void describe(String tableName) throws IOException {
        requireDatabase();
        TableSchema schema = tableStorage.readSchema(tablePath(tableName));
        System.out.println("Table: " + schema.name);
        for (int i = 0; i < schema.columns.size(); i++) {
            ColumnDefinition column = schema.columns.get(i);
            String description = column.name + "  " + column.type;
            if (column.primaryKey) {
                description = description + "  PRIMARY KEY";
            }
            System.out.println(description);
        }
    }

    //INSERT=============================================
    public void insert(String tableName, List<Object> values) throws IOException {
        requireDatabase();
        Path tableFile = tablePath(tableName);
        Path indexFile = indexPath(tableName);
        if (!Files.exists(tableFile)) {
            throw new IllegalStateException("Table does not exist: " + tableName);
        }
        if (!Files.exists(indexFile)) {
            throw new IOException("BST index file is missing for table: " + tableName);
        }
        if (values == null) throw new IllegalArgumentException("INSERT values are required");

        TableSchema schema = tableStorage.readSchema(tableFile);
        if (values.size() != schema.columns.size()) {
            throw new IllegalArgumentException("Expected " + schema.columns.size()
                    + " values, but received " + values.size());
        }

        List<Object> storedValues = new ArrayList<Object>(schema.columns.size());
        for (int i = 0; i < schema.columns.size(); i++) {
            storedValues.add(tableStorage.validateValue(schema.columns.get(i), values.get(i)));
        }

        BinarySearchTreeIndex index = BinarySearchTreeIndex.load(indexFile, indexKeyType(schema));
        ColumnDefinition primaryKeyColumn = primaryKeyColumn(schema);
        Object primaryKey = null;
        if (primaryKeyColumn != null) {
            primaryKey = storedValues.get(0);
            if (index.find(primaryKey) != null) {
                throw new IllegalArgumentException("Duplicate primary key: " + primaryKey);
            }
        }

        try (RandomAccessFile table = new RandomAccessFile(tableFile.toFile(), "rw")) {
            long recordOffset = table.length();
            table.seek(recordOffset);
            try {
                tableStorage.writeRecord(table, schema, storedValues);
                if (primaryKeyColumn != null) {
                    index.insert(primaryKey, recordOffset);
                    index.save(indexFile);
                }
            } catch (IOException | RuntimeException e) {
                table.setLength(recordOffset);
                throw e;
            }
        }
    }

    //SELECT==============================================
    
    //reads one table and projects the requested columns
    //tables with a primary key are read in BST in-order traversal
    //tables without one are read from the file  (simplicity)

    public List<Object[]> select(String tableName, List<String> selectedColumns) throws IOException {
        requireDatabase();
        if (selectedColumns == null || selectedColumns.isEmpty()) {
            throw new IllegalArgumentException("SELECT must name at least one column or use *");
        } //validate column names later after reading the schema
        List<String> tableNames = new ArrayList<String>();
        tableNames.add(tableName);
        QueryResult result = select(tableNames, selectedColumns,
                Collections.<SelectCondition>emptyList());
        return result.rows;
    }

    public QueryResult select(List<String> tableNames, List<String> selectedColumns,
                              List<SelectCondition> conditions) throws IOException {
        requireDatabase();
        if (tableNames == null || tableNames.isEmpty()) {
            throw new IllegalArgumentException("SELECT must name at least one table");
        }
        if (selectedColumns == null || selectedColumns.isEmpty()) {
            throw new IllegalArgumentException("SELECT must name at least one column or use *");
        }
        if (conditions == null) conditions = Collections.emptyList();

        List<TableSchema> schemas = new ArrayList<TableSchema>();
        for (int i = 0; i < tableNames.size(); i++) {
            String tableName = tableNames.get(i);
            Path tableFile = tablePath(tableName);
            if (!Files.exists(tableFile)) {
                throw new IllegalStateException("Table does not exist: " + tableName);
            } //TODO: used VSCODE tab. Check for errors.
            schemas.add(tableStorage.readSchema(tableFile));
        }

        List<ColumnRef> allColumns = buildColumnRefs(schemas);
        List<ColumnRef> selectedRefs = resolveSelectedColumns(allColumns, selectedColumns);
        validateConditions(allColumns, conditions);

        List<List<Object[]>> rowsByTable = new ArrayList<List<Object[]>>();
        for (int i = 0; i < tableNames.size(); i++) {
            rowsByTable.add(readTableRows(i, tableNames.get(i), schemas.get(i),
                    allColumns, conditions));
        }

        List<Object[]> combinedRows = combineRows(rowsByTable);
        List<Object[]> selectedRows = new ArrayList<Object[]>();
        for (int i = 0; i < combinedRows.size(); i++) {
            Object[] row = combinedRows.get(i);
            if (matchesConditions(row, allColumns, conditions)) {
                selectedRows.add(projectRow(row, selectedRefs));
            }
        }

        List<String> resultColumnNames = new ArrayList<String>();
        for (int i = 0; i < selectedRefs.size(); i++) {
            resultColumnNames.add(selectedRefs.get(i).name);
        }
        return new QueryResult(resultColumnNames, selectedRows);
    }

    //PRIMARYKEY LOOKUP========================================================
    //TODO: Note, sorry for excessive comments here. trying to understand the logic. I will remove them later if needed.
    public Long findPrimaryKeyOffset(String tableName, Object key) throws IOException {
        requireDatabase();
        TableSchema schema = tableStorage.readSchema(tablePath(tableName));
        ColumnDefinition primaryKey = primaryKeyColumn(schema); //finds the primary key column in the schema

        //if none
        if (primaryKey == null) {
            throw new IllegalStateException("Table has no primary key: " + tableName);
        }

        //normalize key value to match the type of the primary key column
        Object normalizedKey = tableStorage.validateValue(primaryKey, key);
        return BinarySearchTreeIndex.load(indexPath(tableName), primaryKey.type).find(normalizedKey);
    }

    public Object[] readRecord(String tableName, long recordOffset) throws IOException {
        requireDatabase();
        Path tableFile = tablePath(tableName);


        try (RandomAccessFile table = new RandomAccessFile(tableFile.toFile(), "r")) {
            TableSchema schema = tableStorage.readHeader(table);
            long firstRecordOffset = table.getFilePointer();
            return tableStorage.readRecordAt(table, schema, firstRecordOffset, recordOffset);
        }
    }

    private List<ColumnRef> buildColumnRefs(List<TableSchema> schemas) {
        List<ColumnRef> columns = new ArrayList<ColumnRef>();
        int rowIndex = 0;
        for (int tableIndex = 0; tableIndex < schemas.size(); tableIndex++) {
            TableSchema schema = schemas.get(tableIndex);
            for (int columnIndex = 0; columnIndex < schema.columns.size(); columnIndex++) {
                ColumnDefinition column = schema.columns.get(columnIndex);
                columns.add(new ColumnRef(tableIndex, rowIndex,
                        column.name, column.primaryKey));
                rowIndex++;
            }
        }
        return columns;
    }

    private List<ColumnRef> resolveSelectedColumns(List<ColumnRef> allColumns,
                                                   List<String> selectedColumns) {
        List<ColumnRef> selected = new ArrayList<ColumnRef>();
        if (selectedColumns.size() == 1 && "*".equals(selectedColumns.get(0))) {
            for (int i = 0; i < allColumns.size(); i++) selected.add(allColumns.get(i));
            return selected;
        }
        for (int i = 0; i < selectedColumns.size(); i++) {
            if ("*".equals(selectedColumns.get(i))) {
                throw new IllegalArgumentException("Use * by itself in the SELECT column list");
            }
            selected.add(resolveColumn(allColumns, selectedColumns.get(i)));
        }
        return selected;
    }

    private void validateConditions(List<ColumnRef> allColumns,
                                    List<SelectCondition> conditions) {
        for (int i = 0; i < conditions.size(); i++) {
            SelectCondition condition = conditions.get(i);
            resolveColumn(allColumns, condition.leftAttribute);
            if (condition.rightIsAttribute) {
                resolveColumn(allColumns, (String) condition.rightValue);
            }
        }
    }

    private ColumnRef resolveColumn(List<ColumnRef> allColumns, String name) {
        ColumnRef found = null;
        for (int i = 0; i < allColumns.size(); i++) {
            ColumnRef column = allColumns.get(i);
            if (column.name.equalsIgnoreCase(name)) {
                if (found != null) {
                    throw new IllegalArgumentException("Ambiguous attribute name: " + name);
                }
                found = column;
            }
        }
        if (found == null) throw new IllegalArgumentException("Unknown attribute name: " + name);
        return found;
    }

    private List<Object[]> readTableRows(int tableIndex, String tableName, TableSchema schema,
                                         List<ColumnRef> allColumns,
                                         List<SelectCondition> conditions) throws IOException {
        Path tableFile = tablePath(tableName);
        List<Object[]> rows = new ArrayList<Object[]>();
        ColumnDefinition primaryKey = primaryKeyColumn(schema);
        try (RandomAccessFile table = new RandomAccessFile(tableFile.toFile(), "r")) {
            tableStorage.readHeader(table);
            long firstRecordOffset = table.getFilePointer();
            if (primaryKey == null) {
                while (table.getFilePointer() < table.length()) {
                    rows.add(tableStorage.readRecord(table, schema));
                }
                return rows;
            }

            Path indexFile = indexPath(tableName);
            BinarySearchTreeIndex index = BinarySearchTreeIndex.load(indexFile, primaryKey.type);
            PrimaryKeyLookup lookup = findPrimaryKeyLookup(tableIndex, primaryKey,
                    allColumns, conditions);
            if (lookup.applicable) {
                if (lookup.compatible) {
                    Long offset = index.find(lookup.key);
                    if (offset != null) {
                        rows.add(tableStorage.readRecordAt(table, schema,
                                firstRecordOffset, offset.longValue()));
                    }
                }
                return rows;
            }

            List<BinarySearchTreeIndex.Entry> entries = index.inOrderEntries();
            for (int i = 0; i < entries.size(); i++) {
                long offset = entries.get(i).recordOffset;
                rows.add(tableStorage.readRecordAt(table, schema, firstRecordOffset, offset));
            }
        }
        return rows;
    }

    private PrimaryKeyLookup findPrimaryKeyLookup(int tableIndex, ColumnDefinition primaryKey,
                                                   List<ColumnRef> allColumns,
                                                   List<SelectCondition> conditions) {
        for (int i = 1; i < conditions.size(); i++) {
            if (!"AND".equalsIgnoreCase(conditions.get(i).connector)) {
                return new PrimaryKeyLookup(false, false, null);
            }
        }
        for (int i = 0; i < conditions.size(); i++) {
            SelectCondition condition = conditions.get(i);
            if (!"=".equals(condition.operator) || condition.rightIsAttribute) continue;
            ColumnRef leftColumn = resolveColumn(allColumns, condition.leftAttribute);
            if (leftColumn.tableIndex == tableIndex && leftColumn.primaryKey) {
                Object normalizedKey = normalizeLookupKey(primaryKey.type, condition.rightValue);
                if (normalizedKey == null) {
                    return new PrimaryKeyLookup(true, false, null);
                }
                return new PrimaryKeyLookup(true, true, normalizedKey);
            }
        }
        return new PrimaryKeyLookup(false, false, null);
    }

    private Object normalizeLookupKey(String type, Object value) {
        if ("TEXT".equalsIgnoreCase(type)) {
            if (value instanceof String) return value;
            return null;
        }
        if (!(value instanceof Number)) return null;
        Number number = (Number) value;
        if ("FLOAT".equalsIgnoreCase(type)) {
            return Float.valueOf(number.floatValue());
        }
        if ("INTEGER".equalsIgnoreCase(type)) {
            double numericValue = number.doubleValue();
            if (numericValue < Integer.MIN_VALUE || numericValue > Integer.MAX_VALUE) return null;
            if (numericValue != Math.rint(numericValue)) return null;
            return Integer.valueOf((int) numericValue);
        }
        return null;
    }

    private List<Object[]> combineRows(List<List<Object[]>> rowsByTable) {
        List<Object[]> combinations = new ArrayList<Object[]>();
        combinations.add(new Object[0]);
        for (int tableIndex = 0; tableIndex < rowsByTable.size(); tableIndex++) {
            List<Object[]> nextCombinations = new ArrayList<Object[]>();
            List<Object[]> tableRows = rowsByTable.get(tableIndex);
            for (int combinationIndex = 0; combinationIndex < combinations.size(); combinationIndex++) {
                Object[] previous = combinations.get(combinationIndex);
                for (int rowIndex = 0; rowIndex < tableRows.size(); rowIndex++) {
                    Object[] sourceRow = tableRows.get(rowIndex);
                    Object[] combined = new Object[previous.length + sourceRow.length];
                    System.arraycopy(previous, 0, combined, 0, previous.length);
                    System.arraycopy(sourceRow, 0, combined, previous.length, sourceRow.length);
                    nextCombinations.add(combined);
                }
            }
            combinations = nextCombinations;
        }
        return combinations;
    }

    private Object[] projectRow(Object[] fullRow, List<ColumnRef> selectedColumns) {
        Object[] selectedRow = new Object[selectedColumns.size()];
        for (int i = 0; i < selectedColumns.size(); i++) {
            selectedRow[i] = fullRow[selectedColumns.get(i).rowIndex];
        }
        return selectedRow;
    }

    private boolean matchesConditions(Object[] row, List<ColumnRef> allColumns,
                                      List<SelectCondition> conditions) {
        if (conditions.isEmpty()) return true;
        boolean anyGroupMatches = false;
        boolean currentAndGroupMatches = evaluateCondition(row, allColumns, conditions.get(0));
        for (int i = 1; i < conditions.size(); i++) {
            SelectCondition condition = conditions.get(i);
            boolean conditionMatches = evaluateCondition(row, allColumns, condition);
            if ("AND".equalsIgnoreCase(condition.connector)) {
                currentAndGroupMatches = currentAndGroupMatches && conditionMatches;
            } else if ("OR".equalsIgnoreCase(condition.connector)) {
                if (currentAndGroupMatches) anyGroupMatches = true;
                currentAndGroupMatches = conditionMatches;
            } else {
                throw new IllegalArgumentException("WHERE conditions must be joined with AND or OR");
            }
        }
        return anyGroupMatches || currentAndGroupMatches;
    }

    private boolean evaluateCondition(Object[] row, List<ColumnRef> allColumns,
                                      SelectCondition condition) {
        ColumnRef leftColumn = resolveColumn(allColumns, condition.leftAttribute);
        Object leftValue = row[leftColumn.rowIndex];
        Object rightValue = condition.rightValue;
        if (condition.rightIsAttribute) {
            ColumnRef rightColumn = resolveColumn(allColumns, (String) condition.rightValue);
            rightValue = row[rightColumn.rowIndex];
        }

        int comparison = compareValues(leftValue, rightValue);
        if ("=".equals(condition.operator)) return comparison == 0;
        if ("!=".equals(condition.operator)) return comparison != 0;
        if ("<".equals(condition.operator)) return comparison < 0;
        if (">".equals(condition.operator)) return comparison > 0;
        if ("<=".equals(condition.operator)) return comparison <= 0;
        if (">=".equals(condition.operator)) return comparison >= 0;
        throw new IllegalArgumentException("Unsupported comparison operator: " + condition.operator);
    }

    private int compareValues(Object leftValue, Object rightValue) {
        if (leftValue instanceof Number && rightValue instanceof Number) {
            return Double.compare(((Number) leftValue).doubleValue(),
                    ((Number) rightValue).doubleValue());
        }
        if (leftValue instanceof String && rightValue instanceof String) {
            return ((String) leftValue).compareToIgnoreCase((String) rightValue);
        }
        throw new IllegalArgumentException("WHERE values must have compatible types");
    }

    public static final class QueryResult {
        public final List<String> columnNames;
        public final List<Object[]> rows;

        private QueryResult(List<String> columnNames, List<Object[]> rows) {
            this.columnNames = Collections.unmodifiableList(
                    new ArrayList<String>(columnNames));
            this.rows = Collections.unmodifiableList(new ArrayList<Object[]>(rows));
        }
    }

    private static final class ColumnRef {
        private final int tableIndex;
        private final int rowIndex;
        private final String name;
        private final boolean primaryKey;

        private ColumnRef(int tableIndex, int rowIndex, String name, boolean primaryKey) {
            this.tableIndex = tableIndex;
            this.rowIndex = rowIndex;
            this.name = name;
            this.primaryKey = primaryKey;
        }
    }

    private static final class PrimaryKeyLookup {
        private final boolean applicable;
        private final boolean compatible;
        private final Object key;

        private PrimaryKeyLookup(boolean applicable, boolean compatible, Object key) {
            this.applicable = applicable;
            this.compatible = compatible;
            this.key = key;
        }
    }

    private ColumnDefinition primaryKeyColumn(TableSchema schema) {
        for (int i = 0; i < schema.columns.size(); i++) {
            ColumnDefinition column = schema.columns.get(i);
            if (column.primaryKey) return column;
        }
        return null;
    }

    private String indexKeyType(TableSchema schema) {
        ColumnDefinition primaryKey = primaryKeyColumn(schema);
        if (primaryKey == null) return "NONE";
        return primaryKey.type;
    }

    private Path tablePath(String name) {
        return currentDatabase.resolve(safe(name).toLowerCase(Locale.ROOT) + ".tbl");
    }

    private Path indexPath(String name) {
        return currentDatabase.resolve(safe(name).toLowerCase(Locale.ROOT) + ".idx");
    }

    private void requireDatabase() {
        if (currentDatabase == null) {
            throw new IllegalStateException("Select a database first with USE");
        }
    }

    private Path databasePath(String name) {
        return dataRoot.resolve(safe(name).toLowerCase(Locale.ROOT));
    }

    private String safe(String name) {
        if (name == null || !name.matches("[A-Za-z][A-Za-z0-9_]{0,19}")) {
            throw new IllegalArgumentException("Invalid identifier: " + name);
        }
        return name;
    }
}
