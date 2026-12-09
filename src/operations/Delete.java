package operations;

import model.SelectCondition;
import storage.DatabaseEngine;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Runs DELETE for a table, optionally using WHERE conditions. */
public class Delete implements Command {
    private final String tableName;
    private final List<SelectCondition> conditions;

    public Delete(String tableName, List<SelectCondition> conditions) {
        this.tableName = tableName;
        this.conditions = Collections.unmodifiableList(new ArrayList<SelectCondition>(conditions));
    }

    @Override
    public boolean execute(DatabaseEngine database) throws IOException {
        int count = database.delete(tableName, conditions);
        System.out.println(count + " row" + (count == 1 ? "" : "s") + " deleted.");
        return false;
    }
}
