package operations;

import storage.DatabaseEngine;
import java.io.IOException;

/** Prints one table's schema or the schemas of all tables. */
public class Describe implements Command {
    private final String tableName;
    public Describe(String tableName) { this.tableName = tableName; }
    public boolean execute(DatabaseEngine database) throws IOException {
        if (tableName == null) database.describeAll();
        else database.describe(tableName);
        return false;
    }
}

