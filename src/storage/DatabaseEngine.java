package storage;

import model.ColumnDefinition;
import model.TableSchema;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Database and file operations. Persistent files are stored under ./data. */
public class DatabaseEngine {
    private static final int TABLE_MAGIC = 0x434F5343; // "COSC"
    private static final int TABLE_VERSION = 1;
    private static final int INTEGER_BYTES = 4;
    private static final int FLOAT_BYTES = 4;
    private static final int TEXT_MAX_CHARACTERS = 100;

    private final Path dataRoot = Paths.get("data");
    private Path currentDatabase;

    public void createDatabase(String name) throws IOException {
        Files.createDirectories(databasePath(name));
    }

    public void useDatabase(String name) throws IOException {
        Path directory = databasePath(name);
        if (!Files.isDirectory(directory)) throw new IllegalStateException("Database does not exist: " + name);
        currentDatabase = directory;
    }

    // Creates the table file with its schema at the front and a separate empty BST index file.
    public void createTable(TableSchema schema) throws IOException {
        requireDatabase();
        validateSchema(schema);

        Path tableFile = tablePath(schema.name);
        Path indexFile = indexPath(schema.name);
        if (Files.exists(tableFile) || Files.exists(indexFile)) {
            throw new IllegalStateException("Table already exists: " + schema.name);
        }

        try {
            try (RandomAccessFile table = new RandomAccessFile(tableFile.toFile(), "rw")) {
                writeTableHeader(table, schema);
            }
            new BinarySearchTreeIndex(indexKeyType(schema)).save(indexFile);
        } catch (IOException | RuntimeException e) {
            // If either half of table creation fails, remove the incomplete new files.
            Files.deleteIfExists(tableFile);
            Files.deleteIfExists(indexFile);
            throw e;
        }
    }

    // describe command
    public void describe(String tableName) throws IOException {
        requireDatabase();
        TableSchema schema = readTableSchema(tableName);
        System.out.println("Table: " + schema.name);
        for (ColumnDefinition column : schema.columns) {
            System.out.println(column.name + "  " + column.type
                    + (column.primaryKey ? "  PRIMARY KEY" : ""));
        }
    }

    // ==================== INSERT ====================
    // Validates a row, appends it to the table, and updates the separate BST index.
    public void insert(String tableName, List<Object> values) throws IOException {
        requireDatabase();
        Path tableFile = tablePath(tableName);
        Path indexFile = indexPath(tableName);
        if (!Files.exists(tableFile)) throw new IllegalStateException("Table does not exist: " + tableName);
        if (!Files.exists(indexFile)) throw new IOException("BST index file is missing for table: " + tableName);
        if (values == null) throw new IllegalArgumentException("INSERT values are required");

        // Read the authoritative schema from the header instead of relying on a sidecar schema file.
        TableSchema schema = readTableSchema(tableName);
        if (values.size() != schema.columns.size()) {
            throw new IllegalArgumentException("Expected " + schema.columns.size()
                    + " values, but received " + values.size());
        }

        //convert values to the table's declared Java types before writing anything.
        List<Object> storedValues = new ArrayList<Object>(schema.columns.size());
        for (int i = 0; i < schema.columns.size(); i++) {
            storedValues.add(validateValue(schema.columns.get(i), values.get(i)));
        }

        //load the persisted BST. A primary-key duplicate is rejected before the row is appended.
        //TODO: Edit this to use a temporary file and atomic move to avoid leaving a partial index if the insert fails.
        BinarySearchTreeIndex index = BinarySearchTreeIndex.load(indexFile, indexKeyType(schema));
        ColumnDefinition primaryKeyColumn = primaryKeyColumn(schema);
        Object primaryKey = primaryKeyColumn == null ? null
                : storedValues.get(schema.columns.indexOf(primaryKeyColumn));
        if (primaryKeyColumn != null && index.find(primaryKey) != null) {
            throw new IllegalArgumentException("Duplicate primary key: " + primaryKey);
        }

        //record the current end-of-file offset/pointer stored in the BST.
        try (RandomAccessFile table = new RandomAccessFile(tableFile.toFile(), "rw")) {
            long recordOffset = table.length();
            table.seek(recordOffset);
            try {
                writeRecord(table, schema, storedValues);
                if (primaryKeyColumn != null) {
                    index.insert(primaryKey, recordOffset);
                    index.save(indexFile);
                }
            } catch (IOException | RuntimeException e) {
                //avoids leaving a partial row if the row write or index update fails.
                table.setLength(recordOffset);
                throw e;
            }
        }
    }
    // ================== END INSERT ===================
    //SELECT============================================
    

















    // ============ PRIMARY-KEY LOOKUP / READ ===========
    //Looks up a primary key in the BST and returns its record's table-file offset
    public Long findPrimaryKeyOffset(String tableName, Object key) throws IOException {
        requireDatabase();
        TableSchema schema = readTableSchema(tableName);
        ColumnDefinition primaryKey = primaryKeyColumn(schema);
        if (primaryKey == null) throw new IllegalStateException("Table has no primary key: " + tableName);
        Object normalizedKey = validateValue(primaryKey, key);
        return BinarySearchTreeIndex.load(indexPath(tableName), primaryKey.type).find(normalizedKey);
    }

    //reads one tuple at a byte offset previously obtained from the BST index. 
    public Object[] readRecord(String tableName, long recordOffset) throws IOException {
        requireDatabase();
        Path tableFile = tablePath(tableName);
        try (RandomAccessFile table = new RandomAccessFile(tableFile.toFile(), "r")) {
            TableSchema schema = readTableHeader(table);
            long firstRecordOffset = table.getFilePointer();
            if (recordOffset < firstRecordOffset || recordOffset >= table.length()) {
                throw new IllegalArgumentException("Record offset is outside the table's tuple area");
            }
            table.seek(recordOffset);
            return readRecord(table, schema);
        }
    }
    // ========== END PRIMARY-KEY LOOKUP / READ =========

    private void validateSchema(TableSchema schema) {
        if (schema == null || schema.name == null) throw new IllegalArgumentException("Table schema is required");
        safe(schema.name);
        if (schema.columns == null || schema.columns.isEmpty()) {
            throw new IllegalArgumentException("A table must have at least one column");
        }
        Set<String> names = new HashSet<String>();
        for (int i = 0; i < schema.columns.size(); i++) {
            ColumnDefinition column = schema.columns.get(i);
            if (column == null || column.name == null) throw new IllegalArgumentException("Column definition is required");
            safe(column.name);
            if (!names.add(column.name.toLowerCase(Locale.ROOT))) {
                throw new IllegalArgumentException("Duplicate column name: " + column.name);
            }
            typeCode(column.type);
            if (column.primaryKey && i != 0) {
                throw new IllegalArgumentException("The assignment allows the primary key on the first column only");
            }
        }
    }

    //Writes the schema fields that make up the table file's header. 
    private void writeTableHeader(RandomAccessFile table, TableSchema schema) throws IOException {
        table.writeInt(TABLE_MAGIC);
        table.writeInt(TABLE_VERSION);
        table.writeUTF(schema.name);
        table.writeInt(schema.columns.size());
        for (ColumnDefinition column : schema.columns) {
            table.writeUTF(column.name);
            table.writeByte(typeCode(column.type));
            table.writeInt(domainSize(column.type));
            table.writeBoolean(column.primaryKey);
        }
    }

    //reads and validates the header, leaving the file pointer at the first tuple. 
    private TableSchema readTableHeader(RandomAccessFile table) throws IOException {
        table.seek(0);
        if (table.readInt() != TABLE_MAGIC) throw new IOException("Invalid table-file header");
        if (table.readInt() != TABLE_VERSION) throw new IOException("Unsupported table-file version");
        String tableName = table.readUTF();
        safe(tableName);
        int columnCount = table.readInt();
        if (columnCount < 1 || columnCount > 256) throw new IOException("Invalid column count in table header");

        List<ColumnDefinition> columns = new ArrayList<ColumnDefinition>(columnCount);
        Set<String> names = new HashSet<String>();
        for (int i = 0; i < columnCount; i++) {
            String columnName = table.readUTF();
            safe(columnName);
            if (!names.add(columnName.toLowerCase(Locale.ROOT))) throw new IOException("Duplicate column in table header");
            String type = typeName(table.readByte());
            int storedSize = table.readInt();
            if (storedSize != domainSize(type)) throw new IOException("Invalid column size in table header");
            boolean primaryKey = table.readBoolean();
            if (primaryKey && i != 0) throw new IOException("Primary key is not the first table column");
            columns.add(new ColumnDefinition(columnName, type, primaryKey));
        }
        return new TableSchema(tableName, columns);
    }

    private TableSchema readTableSchema(String tableName) throws IOException {
        Path file = tablePath(tableName);
        if (!Files.exists(file)) throw new IllegalStateException("Table does not exist: " + tableName);
        try (RandomAccessFile table = new RandomAccessFile(file.toFile(), "r")) {
            return readTableHeader(table);
        }
    }

    // ================= TUPLE I/O HELPERS ==============
    // INSERT uses this to encode values after validation.
    private void writeRecord(RandomAccessFile table, TableSchema schema, List<Object> values) throws IOException {
        for (int i = 0; i < schema.columns.size(); i++) {
            String type = schema.columns.get(i).type.toUpperCase(Locale.ROOT);
            Object value = values.get(i);
            if ("INTEGER".equals(type)) table.writeInt((Integer) value);
            else if ("FLOAT".equals(type)) table.writeFloat((Float) value);
            else table.writeUTF((String) value);
        }
    }

    private Object[] readRecord(RandomAccessFile table, TableSchema schema) throws IOException {
        Object[] values = new Object[schema.columns.size()];
        for (int i = 0; i < schema.columns.size(); i++) {
            String type = schema.columns.get(i).type;
            if ("INTEGER".equals(type)) values[i] = table.readInt();
            else if ("FLOAT".equals(type)) values[i] = table.readFloat();
            else values[i] = table.readUTF();
        }
        return values;
    }

    // =============== VALUE VALIDATION =================
    /** Enforces each column's domain and returns the exact value type stored on disk. */
    private Object validateValue(ColumnDefinition column, Object value) {
        if (value == null) throw new IllegalArgumentException("NULL values are not supported");
        String type = column.type.toUpperCase(Locale.ROOT);
        if ("INTEGER".equals(type)) {
            if (!(value instanceof Integer)) throw new IllegalArgumentException("Column " + column.name + " requires an INTEGER value");
            return value;
        }
        if ("FLOAT".equals(type)) {
            if (!(value instanceof Integer) && !(value instanceof Float)) {
                throw new IllegalArgumentException("Column " + column.name + " requires a FLOAT value");
            }
            float number = ((Number) value).floatValue();
            if (Float.isNaN(number) || Float.isInfinite(number)) {
                throw new IllegalArgumentException("Column " + column.name + " requires a finite FLOAT value");
            }
            return Float.valueOf(number);
        }
        if ("TEXT".equals(type)) {
            if (!(value instanceof String)) throw new IllegalArgumentException("Column " + column.name + " requires a TEXT value");
            String text = (String) value;
            if (text.length() > TEXT_MAX_CHARACTERS) {
                throw new IllegalArgumentException("TEXT values may contain at most " + TEXT_MAX_CHARACTERS + " characters");
            }
            return text;
        }
        throw new IllegalArgumentException("Unsupported column type: " + column.type);
    }
    // ============= END VALUE VALIDATION ===============

    private int typeCode(String type) {
        if (type == null) throw new IllegalArgumentException("Column type is required");
        String normalized = type.toUpperCase(Locale.ROOT);
        if ("INTEGER".equals(normalized)) return 1;
        if ("TEXT".equals(normalized)) return 2;
        if ("FLOAT".equals(normalized)) return 3;
        throw new IllegalArgumentException("Unsupported column type: " + type);
    }

    private String typeName(byte code) throws IOException {
        if (code == 1) return "INTEGER";
        if (code == 2) return "TEXT";
        if (code == 3) return "FLOAT";
        throw new IOException("Unknown column type code in table header: " + code);
    }

    private int domainSize(String type) {
        int code = typeCode(type);
        if (code == 1) return INTEGER_BYTES;
        if (code == 2) return TEXT_MAX_CHARACTERS;
        return FLOAT_BYTES;
    }

    private ColumnDefinition primaryKeyColumn(TableSchema schema) {
        for (ColumnDefinition column : schema.columns) if (column.primaryKey) return column;
        return null;
    }

    private String indexKeyType(TableSchema schema) {
        ColumnDefinition primaryKey = primaryKeyColumn(schema);
        return primaryKey == null ? "NONE" : primaryKey.type;
    }

    private Path tablePath(String name) {
        return currentDatabase.resolve(safe(name).toLowerCase(Locale.ROOT) + ".tbl");
    }

    private Path indexPath(String name) {
        return currentDatabase.resolve(safe(name).toLowerCase(Locale.ROOT) + ".idx");
    }

    private void requireDatabase() {
        if (currentDatabase == null) throw new IllegalStateException("Select a database first with USE");
    }

    private Path databasePath(String name) { return dataRoot.resolve(safe(name).toLowerCase(Locale.ROOT)); }

    private String safe(String name) {
        if (name == null || !name.matches("[A-Za-z][A-Za-z0-9_]{0,19}")) {
            throw new IllegalArgumentException("Invalid identifier: " + name);
        }
        return name;
    }
}
