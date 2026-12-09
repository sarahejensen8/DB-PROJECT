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

/** Runs database operations and coordinates the table files and primary-key indexes. */
public class DatabaseEngine {
    private final Path dataRoot = Paths.get("data");
    private final TableFileStorage tableStorage = new TableFileStorage();
    // USE sets this path; later commands read and write files inside it.
    private Path currentDatabase;

    public void createDatabase(String name) throws IOException {
        // A database is a directory that holds its table and index files.
        Files.createDirectories(databasePath(name));
    }

    public void useDatabase(String name) throws IOException {
        Path directory = databasePath(name);
        if (!Files.isDirectory(directory)) {
            throw new IllegalStateException("Database does not exist: " + name);
        }
        currentDatabase = directory;
    }

    public void createTable(TableSchema schema) throws IOException {
        requireDatabase();
        tableStorage.validateSchema(schema);

        Path tableFile = tablePath(schema.name);
        Path indexFile = indexPath(schema.name);
        if (Files.exists(tableFile) || Files.exists(indexFile)) {
            throw new IllegalStateException("Table already exists: " + schema.name);
        }

        try {
            // The schema goes in the table file; each table also gets its own index file.
            try (RandomAccessFile table = new RandomAccessFile(tableFile.toFile(), "rw")) {
                tableStorage.writeHeader(table, schema);
            }
            new BinarySearchTreeIndex(indexKeyType(schema)).save(indexFile);
        } catch (IOException | RuntimeException e) {
            // Do not leave half of a table behind if creating either file fails.
            Files.deleteIfExists(tableFile);
            Files.deleteIfExists(indexFile);
            throw e;
        }
    }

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

    public void describeAll() throws IOException {
        requireDatabase();
        try (java.util.stream.Stream<Path> files = Files.list(currentDatabase)
                .filter(path -> path.getFileName().toString().endsWith(".tbl"))) {
            java.util.Iterator<Path> iterator = files.iterator();
            boolean found = false;
            java.util.ArrayList<String> names = new java.util.ArrayList<String>();
            while (iterator.hasNext()) names.add(iterator.next().getFileName().toString());
            Collections.sort(names);
            for (int i = 0; i < names.size(); i++) {
                String name = names.get(i).substring(0, names.get(i).length() - 4);
                describe(name);
                found = true;
            }
            if (!found) System.out.println("No tables found");
        }
    }

    public void renameTable(String tableName, List<String> attributeNames) throws IOException {
        requireDatabase();
        Path tableFile = tablePath(tableName);
        Path indexFile = indexPath(tableName);
        if (!Files.exists(tableFile)) throw new IllegalStateException("Table does not exist: " + tableName);
        TableSchema oldSchema = tableStorage.readSchema(tableFile);
        if (attributeNames == null || attributeNames.size() != oldSchema.columns.size()) {
            throw new IllegalArgumentException("The attribute list must have "
                    + oldSchema.columns.size() + " names");
        }

        List<ColumnDefinition> columns = new ArrayList<ColumnDefinition>();
        java.util.HashSet<String> names = new java.util.HashSet<String>();
        for (int i = 0; i < attributeNames.size(); i++) {
            String name = attributeNames.get(i);
            if (!name.matches("[A-Za-z][A-Za-z0-9]{0,19}")) {
                throw new IllegalArgumentException("Invalid identifier: " + name);
            }
            if (!names.add(name.toLowerCase(Locale.ROOT))) {
                throw new IllegalArgumentException("Duplicate column name: " + name);
            }
            ColumnDefinition old = oldSchema.columns.get(i);
            columns.add(new ColumnDefinition(name, old.type, old.primaryKey));
        }
        TableSchema newSchema = new TableSchema(oldSchema.name, columns);

        // Keep the existing row values, but write a new header with the renamed columns.
        List<Object[]> rows = readAllRows(tableFile, oldSchema);
        rewriteTable(tableFile, indexFile, newSchema, rows);
    }

    public int update(String tableName, List<model.UpdateAssignment> assignments,
                      List<SelectCondition> conditions) throws IOException {
        requireDatabase();
        Path tableFile = tablePath(tableName);
        Path indexFile = indexPath(tableName);
        if (!Files.exists(tableFile)) throw new IllegalStateException("Table does not exist: " + tableName);
        TableSchema schema = tableStorage.readSchema(tableFile);

        java.util.HashMap<String, Object> updates = new java.util.HashMap<String, Object>();
        java.util.HashSet<String> updateNames = new java.util.HashSet<String>();
        for (model.UpdateAssignment assignment : assignments) {
            ColumnDefinition column = findColumn(schema, assignment.attributeName);
            if (!updateNames.add(column.name.toLowerCase(Locale.ROOT))) {
                throw new IllegalArgumentException("Duplicate UPDATE column: " + column.name);
            }
            updates.put(column.name.toLowerCase(Locale.ROOT),
                    tableStorage.validateValue(column, assignment.value));
        }

        List<TableSchema> schemas = java.util.Collections.singletonList(schema);
        List<ColumnRef> allColumns = buildColumnRefs(schemas);
        validateConditions(allColumns, conditions);
        // Apply changes in memory first so invalid values or duplicate keys do not get saved.
        List<Object[]> rows = readAllRows(tableFile, schema);
        List<Object[]> updatedRows = new ArrayList<Object[]>();
        int count = 0;
        for (Object[] row : rows) {
            if (matchesConditions(row, allColumns, conditions)) {
                count++;
                Object[] updated = row.clone();
                for (int i = 0; i < schema.columns.size(); i++) {
                    ColumnDefinition column = schema.columns.get(i);
                    String key = column.name.toLowerCase(Locale.ROOT);
                    if (updates.containsKey(key)) updated[i] = updates.get(key);
                }
                updatedRows.add(updated);
            } else {
                updatedRows.add(row);
            }
        }
        validateUniquePrimaryKeys(schema, updatedRows);
        rewriteTable(tableFile, indexFile, schema, updatedRows);
        return count;
    }

    public int delete(String tableName, List<SelectCondition> conditions) throws IOException {
        requireDatabase();
        Path tableFile = tablePath(tableName);
        Path indexFile = indexPath(tableName);
        if (!Files.exists(tableFile)) throw new IllegalStateException("Table does not exist: " + tableName);
        TableSchema schema = tableStorage.readSchema(tableFile);

        if (conditions == null || conditions.isEmpty()) {
            // DELETE without WHERE removes the whole table, not just its rows.
            int count = readAllRows(tableFile, schema).size();
            Files.deleteIfExists(tableFile);
            Files.deleteIfExists(indexFile);
            return count;
        }

        List<TableSchema> schemas = java.util.Collections.singletonList(schema);
        List<ColumnRef> allColumns = buildColumnRefs(schemas);
        validateConditions(allColumns, conditions);
        List<Object[]> rows = readAllRows(tableFile, schema);
        List<Object[]> remaining = new ArrayList<Object[]>();
        int count = 0;
        for (Object[] row : rows) {
            if (matchesConditions(row, allColumns, conditions)) count++;
            else remaining.add(row);
        }
        rewriteTable(tableFile, indexFile, schema, remaining);
        return count;
    }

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
            // Check the index before writing so duplicate keys never reach the table file.
            primaryKey = storedValues.get(primaryKeyIndex(schema));
            if (index.find(primaryKey) != null) {
                throw new IllegalArgumentException("Duplicate primary key: " + primaryKey);
            }
        }

        try (RandomAccessFile table = new RandomAccessFile(tableFile.toFile(), "rw")) {
            // Save the row's starting position so the index can point directly to it.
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

    public List<Object[]> select(String tableName, List<String> selectedColumns) throws IOException {
        requireDatabase();
        if (selectedColumns == null || selectedColumns.isEmpty()) {
            throw new IllegalArgumentException("SELECT must name at least one column or use *");
        }
        List<String> tableNames = new ArrayList<String>();
        tableNames.add(tableName);
        QueryResult result = select(tableNames, selectedColumns,
                Collections.<SelectCondition>emptyList());
        return result.rows;
    }

    public QueryResult aggregate(String function, String attribute,
                                 List<String> tableNames,
                                 List<SelectCondition> conditions) throws IOException {
        requireDatabase();
        String normalized = function == null ? "" : function.toUpperCase(Locale.ROOT);
        if ("COUNT".equals(normalized)) {
            // COUNT(*) counts the rows left after the WHERE conditions are applied.
            QueryResult result = select(tableNames, java.util.Arrays.asList("*"), conditions);
            List<Object[]> rows = new ArrayList<Object[]>();
            rows.add(new Object[]{Integer.valueOf(result.rows.size())});
            return new QueryResult(java.util.Arrays.asList("COUNT(*)"), rows);
        }
        if (!"MIN".equals(normalized) && !"MAX".equals(normalized) && !"AVERAGE".equals(normalized)) {
            throw new IllegalArgumentException("Unsupported aggregate function: " + function);
        }

        QueryResult result = select(tableNames,
                java.util.Arrays.asList(attribute), conditions);
        if (result.rows.isEmpty()) return new QueryResult(
                java.util.Arrays.asList(normalized + "(" + attribute + ")"),
                java.util.Collections.<Object[]>emptyList());

        Object aggregateValue = null;
        for (Object[] row : result.rows) {
            Object value = row[0];
            if (aggregateValue == null) aggregateValue = value;
            if ("MIN".equals(normalized) && compareValues(value, aggregateValue) < 0) {
                aggregateValue = value;
            } else if ("MAX".equals(normalized) && compareValues(value, aggregateValue) > 0) {
                aggregateValue = value;
            }
        }
        if ("AVERAGE".equals(normalized)) {
            boolean allFloat = true;
            float floatSum = 0.0f;
            double sum = 0.0;
            for (Object[] row : result.rows) {
                if (!(row[0] instanceof Number)) {
                    throw new IllegalArgumentException("AVERAGE requires a numeric attribute");
                }
                if (!(row[0] instanceof Float)) allFloat = false;
                sum += ((Number) row[0]).doubleValue();
                if (row[0] instanceof Float) floatSum += (Float) row[0];
            }
            aggregateValue = allFloat
                    ? Float.valueOf(floatSum / result.rows.size())
                    : Double.valueOf(sum / result.rows.size());
        }
        String outputName = normalized + "(" + attribute + ")";
        List<Object[]> rows = new ArrayList<Object[]>();
        rows.add(new Object[]{aggregateValue});
        return new QueryResult(java.util.Arrays.asList(outputName), rows);
    }

    public void let(String tableName, String keyAttribute, List<String> tableNames,
                    List<String> selectedColumns,
                    List<SelectCondition> conditions) throws IOException {
        requireDatabase();
        if (tableNames == null || tableNames.isEmpty()) {
            throw new IllegalArgumentException("LET must name at least one table");
        }
        if (selectedColumns == null || selectedColumns.isEmpty()) {
            throw new IllegalArgumentException("LET SELECT must name at least one column");
        }

        List<TableSchema> schemas = new ArrayList<TableSchema>();
        for (String name : tableNames) {
            Path tableFile = tablePath(name);
            if (!Files.exists(tableFile)) throw new IllegalStateException("Table does not exist: " + name);
            schemas.add(tableStorage.readSchema(tableFile));
        }
        List<ColumnRef> allColumns = buildColumnRefs(schemas);
        List<ColumnRef> selectedRefs = resolveSelectedColumns(allColumns, selectedColumns);

        ColumnRef keyRef = null;
        for (ColumnRef ref : selectedRefs) {
            if (allColumns.get(ref.rowIndex).name.equalsIgnoreCase(keyAttribute)) {
                keyRef = ref;
                break;
            }
        }
        if (keyRef == null) {
            throw new IllegalArgumentException("LET key must be one of the selected attributes");
        }

        // Keep the SELECT column order; the chosen key does not have to be the first column.
        List<ColumnDefinition> columns = new ArrayList<ColumnDefinition>();
        for (ColumnRef ref : selectedRefs) {
            ColumnDefinition source = schemas.get(ref.tableIndex).columns.get(
                    ref.rowIndex - columnOffset(schemas, ref.tableIndex));
            boolean isKey = ref == keyRef;
            columns.add(new ColumnDefinition(ref.name, source.type, isKey));
        }
        TableSchema resultSchema = new TableSchema(tableName, columns);
        QueryResult result = select(tableNames, selectedColumns, conditions);
        List<Object[]> rows = new ArrayList<Object[]>(result.rows.size());
        for (Object[] row : result.rows) {
            Object[] validated = new Object[row.length];
            for (int i = 0; i < row.length; i++) {
                validated[i] = tableStorage.validateValue(columns.get(i), row[i]);
            }
            rows.add(validated);
        }
        // Check all key values before creating the new table.
        validateUniquePrimaryKeys(resultSchema, rows);
        createTable(resultSchema);
        for (Object[] row : rows) insert(tableName, java.util.Arrays.asList(row));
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
            }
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

    public Long findPrimaryKeyOffset(String tableName, Object key) throws IOException {
        requireDatabase();
        TableSchema schema = tableStorage.readSchema(tablePath(tableName));
        ColumnDefinition primaryKey = primaryKeyColumn(schema);
        if (primaryKey == null) {
            throw new IllegalStateException("Table has no primary key: " + tableName);
        }

        // Convert the search value to the key's table type before looking it up.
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

    private List<Object[]> readAllRows(Path tableFile, TableSchema schema) throws IOException {
        List<Object[]> rows = new ArrayList<Object[]>();
        try (RandomAccessFile table = new RandomAccessFile(tableFile.toFile(), "r")) {
            tableStorage.readHeader(table);
            while (table.getFilePointer() < table.length()) {
                rows.add(tableStorage.readRecord(table, schema));
            }
        }
        return rows;
    }

    private ColumnDefinition findColumn(TableSchema schema, String attributeName) {
        for (ColumnDefinition column : schema.columns) {
            if (column.name.equalsIgnoreCase(attributeName)) return column;
        }
        throw new IllegalArgumentException("Unknown attribute name: " + attributeName);
    }

    private void validateUniquePrimaryKeys(TableSchema schema, List<Object[]> rows) {
        ColumnDefinition primaryKey = primaryKeyColumn(schema);
        if (primaryKey == null) return;
        java.util.HashSet<String> textKeys = new java.util.HashSet<String>();
        java.util.HashSet<Integer> integerKeys = new java.util.HashSet<Integer>();
        java.util.HashSet<Float> floatKeys = new java.util.HashSet<Float>();
        int keyIndex = primaryKeyIndex(schema);
        for (Object[] row : rows) {
            Object key = row[keyIndex];
            boolean duplicate;
            if (key instanceof String) {
                duplicate = !textKeys.add(((String) key).toLowerCase(Locale.ROOT));
            } else if (key instanceof Integer) {
                duplicate = !integerKeys.add((Integer) key);
            } else {
                duplicate = !floatKeys.add((Float) key);
            }
            if (duplicate) throw new IllegalArgumentException("Duplicate primary key: " + key);
        }
    }

    private void rewriteTable(Path tableFile, Path indexFile, TableSchema schema,
                              List<Object[]> rows) throws IOException {
        tableStorage.validateSchema(schema);
        BinarySearchTreeIndex index =
                new BinarySearchTreeIndex(indexKeyType(schema));
        try (RandomAccessFile table = new RandomAccessFile(tableFile.toFile(), "rw")) {
            // Rewriting rows changes their file positions, so rebuild the index with new offsets.
            table.setLength(0);
            tableStorage.writeHeader(table, schema);
            for (Object[] row : rows) {
                long offset = table.length();
                List<Object> values = java.util.Arrays.asList(row);
                tableStorage.writeRecord(table, schema, values);
                ColumnDefinition primaryKey = primaryKeyColumn(schema);
                if (primaryKey != null) index.insert(row[primaryKeyIndex(schema)], offset);
            }
        } catch (IOException | RuntimeException e) {
            throw e;
        }
        index.save(indexFile);
    }

    private List<ColumnRef> buildColumnRefs(List<TableSchema> schemas) {
        List<ColumnRef> columns = new ArrayList<ColumnRef>();
        int rowIndex = 0;
        for (int tableIndex = 0; tableIndex < schemas.size(); tableIndex++) {
            TableSchema schema = schemas.get(tableIndex);
            for (int columnIndex = 0; columnIndex < schema.columns.size(); columnIndex++) {
                ColumnDefinition column = schema.columns.get(columnIndex);
                columns.add(new ColumnRef(tableIndex, rowIndex, schema.name,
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
        int separator = name.indexOf('.');
        String tableName = separator < 0 ? null : name.substring(0, separator);
        String columnName = separator < 0 ? name : name.substring(separator + 1);
        if (columnName.isEmpty() || (separator >= 0
                && (tableName.isEmpty() || name.indexOf('.', separator + 1) >= 0))) {
            throw new IllegalArgumentException("Invalid attribute name: " + name);
        }
        ColumnRef found = null;
        for (int i = 0; i < allColumns.size(); i++) {
            ColumnRef column = allColumns.get(i);
            if (column.name.equalsIgnoreCase(columnName)
                    && (tableName == null || column.tableName.equalsIgnoreCase(tableName))) {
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
                // Without a primary key there is no index to determine row order.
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
                // A primary-key equality can read one matching row directly from the index.
                if (lookup.compatible) {
                    Long offset = index.find(lookup.key);
                    if (offset != null) {
                        rows.add(tableStorage.readRecordAt(table, schema,
                                firstRecordOffset, offset.longValue()));
                    }
                }
                return rows;
            }

            // Other searches follow the BST's sorted order and read each row by its saved offset.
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
        // With OR, skipping rows after a key match could hide other valid results.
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
        // Multiple FROM tables are combined into every possible row pairing.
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
        // Evaluate AND groups first, with OR separating those groups.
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

    private int columnOffset(List<TableSchema> schemas, int tableIndex) {
        int offset = 0;
        for (int i = 0; i < tableIndex; i++) {
            offset += schemas.get(i).columns.size();
        }
        return offset;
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

    /** Holds the column names and rows returned by a SELECT query. */
    public static final class QueryResult {
        public final List<String> columnNames;
        public final List<Object[]> rows;

        private QueryResult(List<String> columnNames, List<Object[]> rows) {
            this.columnNames = Collections.unmodifiableList(
                    new ArrayList<String>(columnNames));
            this.rows = Collections.unmodifiableList(new ArrayList<Object[]>(rows));
        }
    }

    /** Connects a column name to its table and position in a combined query row. */
    private static final class ColumnRef {
        private final int tableIndex;
        private final int rowIndex;
        private final String tableName;
        private final String name;
        private final boolean primaryKey;

        private ColumnRef(int tableIndex, int rowIndex, String tableName,
                          String name, boolean primaryKey) {
            this.tableIndex = tableIndex;
            this.rowIndex = rowIndex;
            this.tableName = tableName;
            this.name = name;
            this.primaryKey = primaryKey;
        }
    }

    /** Describes whether a WHERE clause can use a direct primary-key lookup. */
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

    private int primaryKeyIndex(TableSchema schema) {
        for (int i = 0; i < schema.columns.size(); i++) {
            if (schema.columns.get(i).primaryKey) return i;
        }
        return -1;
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
        if (name == null || !name.matches("[A-Za-z][A-Za-z0-9]{0,19}")) {
            throw new IllegalArgumentException("Invalid identifier: " + name);
        }
        return name;
    }
}
