package operations;

import model.SelectCondition;
import storage.DatabaseEngine;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Saves the result of a SELECT as a new table with a chosen key column. */
public class Let implements Command {
    private final String tableName;
    private final String keyAttribute;
    private final List<String> tableNames;
    private final List<String> selectedColumns;
    private final List<SelectCondition> conditions;

    public Let(String tableName, String keyAttribute, List<String> tableNames,
               List<String> selectedColumns, List<SelectCondition> conditions) {
        this.tableName = tableName;
        this.keyAttribute = keyAttribute;
        this.tableNames = Collections.unmodifiableList(new ArrayList<String>(tableNames));
        this.selectedColumns = Collections.unmodifiableList(new ArrayList<String>(selectedColumns));
        this.conditions = Collections.unmodifiableList(new ArrayList<SelectCondition>(conditions));
    }

    @Override
    public boolean execute(DatabaseEngine database) throws IOException {
        database.let(tableName, keyAttribute, tableNames, selectedColumns, conditions);
        System.out.println("Table created: " + tableName);
        return false;
    }
}
