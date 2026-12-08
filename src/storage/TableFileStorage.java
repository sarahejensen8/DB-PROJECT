package storage;

import model.ColumnDefinition;
import model.TableSchema;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

//Handles the table file format: its schema header and encoded tuple records. 
//THIS WAS INITIALLY IN DATABASE ENGINE !!!! HAD AI MOVE IT TO TABLEFILESTORAGE.JAVA
final class TableFileStorage {
    private static final int TABLE_MAGIC = 0x434F5343; // "COSC"
    private static final int TABLE_VERSION = 1;
    private static final int INTEGER_BYTES = 4;
    private static final int FLOAT_BYTES = 4;
    private static final int TEXT_MAX_CHARACTERS = 100;

    void validateSchema(TableSchema schema) {


        if (schema == null || schema.name == null) {
            throw new IllegalArgumentException("Table schema is required");
        }

        validateIdentifier(schema.name);
        if (schema.columns == null || schema.columns.isEmpty()) {
            throw new IllegalArgumentException("A table must have at least one column");
        }

        Set<String> names = new HashSet<String>();
        boolean hasPrimaryKey = false;

        for (int i = 0; i < schema.columns.size(); i++) {
            ColumnDefinition column = schema.columns.get(i);

            if (column == null || column.name == null) {
                throw new IllegalArgumentException("Column definition is required");
            }

            validateIdentifier(column.name);
            
            if (!names.add(column.name.toLowerCase(Locale.ROOT))) {
                throw new IllegalArgumentException("Duplicate column name: " + column.name);
            }
            
            typeCode(column.type);
            if (column.primaryKey && hasPrimaryKey) {
                throw new IllegalArgumentException("A table can have only one primary key");
            }
            hasPrimaryKey = hasPrimaryKey || column.primaryKey;
        }
    }

    void writeHeader(RandomAccessFile table, TableSchema schema) throws IOException {
        table.writeInt(TABLE_MAGIC);
        table.writeInt(TABLE_VERSION);
        table.writeUTF(schema.name);
        table.writeInt(schema.columns.size());

        //write each column definition in order
        for (int i = 0; i < schema.columns.size(); i++) {
            ColumnDefinition column = schema.columns.get(i);
            table.writeUTF(column.name);
            table.writeByte(typeCode(column.type));
            table.writeInt(domainSize(column.type));
            table.writeBoolean(column.primaryKey);
        }
    }

    TableSchema readSchema(Path tableFile) throws IOException {
        if (!Files.exists(tableFile)) {
            throw new IllegalStateException("Table does not exist: " + tableFile.getFileName());
        }
        try (RandomAccessFile table = new RandomAccessFile(tableFile.toFile(), "r")) {
            return readHeader(table);
        }
    }

    /** Reads the header, leaving the file pointer at the first tuple. */
    TableSchema readHeader(RandomAccessFile table) throws IOException {
        table.seek(0);
        if (table.readInt() != TABLE_MAGIC) throw new IOException("Invalid table-file header");
        if (table.readInt() != TABLE_VERSION) throw new IOException("Unsupported table-file version");
        String tableName = table.readUTF();
        validateIdentifier(tableName);
        int columnCount = table.readInt();
        if (columnCount < 1 || columnCount > 256) {
            throw new IOException("Invalid column count in table header");
        }

        java.util.ArrayList<ColumnDefinition> columns =
                new java.util.ArrayList<ColumnDefinition>(columnCount);
        Set<String> names = new HashSet<String>();
        boolean hasPrimaryKey = false;
        for (int i = 0; i < columnCount; i++) {
            String columnName = table.readUTF();
            validateIdentifier(columnName);
            if (!names.add(columnName.toLowerCase(Locale.ROOT))) {
                throw new IOException("Duplicate column in table header");
            }
            String type = typeName(table.readByte());
            int storedSize = table.readInt();
            if (storedSize != domainSize(type)) {
                throw new IOException("Invalid column size in table header");
            }
            boolean primaryKey = table.readBoolean();
            if (primaryKey && hasPrimaryKey) {
                throw new IOException("Table header declares more than one primary key");
            }
            hasPrimaryKey = hasPrimaryKey || primaryKey;
            columns.add(new ColumnDefinition(columnName, type, primaryKey));
        }
        return new TableSchema(tableName, columns);
    }

    void writeRecord(RandomAccessFile table, TableSchema schema, List<Object> values) throws IOException {
        for (int i = 0; i < schema.columns.size(); i++) {
            String type = schema.columns.get(i).type.toUpperCase(Locale.ROOT);
            Object value = values.get(i);
            if ("INTEGER".equals(type)) {
                table.writeInt((Integer) value);
            } else if ("FLOAT".equals(type)) {
                table.writeFloat((Float) value);
            } else {
                table.writeUTF((String) value);
            }
        }
    }

    Object[] readRecord(RandomAccessFile table, TableSchema schema) throws IOException {
        Object[] values = new Object[schema.columns.size()];
        for (int i = 0; i < schema.columns.size(); i++) {
            String type = schema.columns.get(i).type;
            if ("INTEGER".equals(type)) {
                values[i] = table.readInt();
            } else if ("FLOAT".equals(type)) {
                values[i] = table.readFloat();
            } else {
                values[i] = table.readUTF();
            }
        }
        return values;
    }

    Object[] readRecordAt(RandomAccessFile table, TableSchema schema,
                          long firstRecordOffset, long recordOffset) throws IOException {
        if (recordOffset < firstRecordOffset || recordOffset >= table.length()) {
            throw new IllegalArgumentException("Record offset is outside the table's tuple area");
        }
        table.seek(recordOffset);
        return readRecord(table, schema);
    }

    Object validateValue(ColumnDefinition column, Object value) {
        if (value == null) throw new IllegalArgumentException("NULL values are not supported");
        String type = column.type.toUpperCase(Locale.ROOT);
        if ("INTEGER".equals(type)) {
            if (!(value instanceof Integer)) {
                throw new IllegalArgumentException("Column " + column.name + " requires an INTEGER value");
            }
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
            if (!(value instanceof String)) {
                throw new IllegalArgumentException("Column " + column.name + " requires a TEXT value");
            }
            String text = (String) value;
            if (text.length() > TEXT_MAX_CHARACTERS) {
                throw new IllegalArgumentException("TEXT values may contain at most "
                        + TEXT_MAX_CHARACTERS + " characters");
            }
            return text;
        }
        throw new IllegalArgumentException("Unsupported column type: " + column.type);
    }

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

    private void validateIdentifier(String name) {
        if (name == null || !name.matches("[A-Za-z][A-Za-z0-9]{0,19}")) {
            throw new IllegalArgumentException("Invalid identifier: " + name);
        }
    }
}
