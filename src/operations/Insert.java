package operations;

import storage.DatabaseEngine;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Represents the SQL-like INSERT statement after parsing. */
public class Insert implements Command {
    private final String tableName;
    private final List<Object> values;

    public Insert(String tableName, List<Object> values) {
        this.tableName = tableName;
        this.values = Collections.unmodifiableList(new ArrayList<Object>(values));
    }

    @Override
    public boolean execute(DatabaseEngine database) throws IOException {
        database.insert(tableName, values);
        System.out.println("1 row inserted.");
        return false; // INSERT completes one command so it does not exit the program
    }
}
