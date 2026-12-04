package storage;

import model.ColumnDefinition;
import model.TableSchema;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Database and file operations. Persistent storage is under ./data. */
public class DatabaseEngine {
    private final Path dataRoot = Paths.get("data");
    private Path currentDatabase;

    public void createDatabase(String name) throws IOException {
        Files.createDirectories(databasePath(name));
    }

    public void useDatabase(String name) throws IOException {
        Path dir = databasePath(name);
        if (!Files.isDirectory(dir)) throw new IllegalStateException("Database does not exist: " + name);
        currentDatabase = dir;
    }

    public void createTable(TableSchema schema) throws IOException {
        requireDatabase();
        Path schemaFile = currentDatabase.resolve(safe(schema.name) + ".schema");
        if (Files.exists(schemaFile)) throw new IllegalStateException("Table already exists: " + schema.name);
        List<String> lines = new ArrayList<String>();
        lines.add("table=" + schema.name);
        for (ColumnDefinition column : schema.columns) {
            lines.add("column=" + column.name + "," + column.type + "," + column.primaryKey);
        }
        Files.write(schemaFile, lines, StandardCharsets.UTF_8);
        // Starter placeholders; record storage and the persistent BST are future work.
        Files.createFile(currentDatabase.resolve(safe(schema.name) + ".data"));
        Files.createFile(currentDatabase.resolve(safe(schema.name) + ".index"));
    }

    public void describe(String tableName) throws IOException {
        requireDatabase();
        Path schemaFile = currentDatabase.resolve(safe(tableName) + ".schema");
        if (!Files.exists(schemaFile)) throw new IllegalStateException("Table does not exist: " + tableName);
        for (String line : Files.readAllLines(schemaFile, StandardCharsets.UTF_8)) {
            if (line.startsWith("table=")) System.out.println("Table: " + line.substring(6));
            else if (line.startsWith("column=")) {
                String[] parts = line.substring(7).split(",", -1);
                System.out.println(parts[0] + "  " + parts[1]
                        + (Boolean.parseBoolean(parts[2]) ? "  PRIMARY KEY" : ""));
            }
        }
    }

    private void requireDatabase() {
        if (currentDatabase == null) throw new IllegalStateException("Select a database first with USE");
    }

    private Path databasePath(String name) { return dataRoot.resolve(safe(name).toLowerCase(Locale.ROOT)); }

    private String safe(String name) {
        if (!name.matches("[A-Za-z][A-Za-z0-9_]{0,19}")) {
            throw new IllegalArgumentException("Invalid identifier: " + name);
        }
        return name;
    }
}
