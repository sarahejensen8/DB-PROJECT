package operations;

import storage.DatabaseEngine;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Renames every column in a table. */
public class Rename implements Command {
    private final String tableName;
    private final List<String> attributeNames;

    public Rename(String tableName, List<String> attributeNames) {
        this.tableName = tableName;
        this.attributeNames = Collections.unmodifiableList(new ArrayList<String>(attributeNames));
    }

    @Override
    public boolean execute(DatabaseEngine database) throws IOException {
        database.renameTable(tableName, attributeNames);
        System.out.println("Table renamed: " + tableName);
        return false;
    }
}
