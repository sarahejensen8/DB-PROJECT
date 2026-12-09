package operations;

import model.SelectCondition;
import model.UpdateAssignment;
import storage.DatabaseEngine;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Changes the assigned columns in rows that match the WHERE conditions. */
public class Update implements Command {
    private final String tableName;
    private final List<UpdateAssignment> assignments;
    private final List<SelectCondition> conditions;

    public Update(String tableName, List<UpdateAssignment> assignments,
                  List<SelectCondition> conditions) {
        this.tableName = tableName;
        this.assignments = Collections.unmodifiableList(new ArrayList<UpdateAssignment>(assignments));
        this.conditions = Collections.unmodifiableList(new ArrayList<SelectCondition>(conditions));
    }

    @Override
    public boolean execute(DatabaseEngine database) throws IOException {
        int count = database.update(tableName, assignments, conditions);
        System.out.println(count + " row" + (count == 1 ? "" : "s") + " updated.");
        return false;
    }
}
