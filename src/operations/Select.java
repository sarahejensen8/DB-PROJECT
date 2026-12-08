package operations;

import model.SelectCondition;
import storage.DatabaseEngine;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class Select implements Command {
    private final List<String> tableNames;
    private final List<String> columns;
    private final List<SelectCondition> conditions;

    public Select(String tableName, List<String> columns) {
        List<String> names = new ArrayList<String>();
        names.add(tableName);
        this.tableNames = Collections.unmodifiableList(names);
        this.columns = Collections.unmodifiableList(new ArrayList<String>(columns));
        this.conditions = Collections.emptyList();
    }

    public Select(List<String> tableNames, List<String> columns,
                  List<SelectCondition> conditions) {
        this.tableNames = Collections.unmodifiableList(new ArrayList<String>(tableNames));
        this.columns = Collections.unmodifiableList(new ArrayList<String>(columns));
        this.conditions = Collections.unmodifiableList(
                new ArrayList<SelectCondition>(conditions));
    }

    @Override
    public boolean execute(DatabaseEngine database) throws IOException {
        DatabaseEngine.QueryResult result = database.select(tableNames, columns, conditions);
        if (result.rows.isEmpty()) {
            System.out.println("Nothing found");
            return false;
        }

        StringBuilder header = new StringBuilder();
        for (int i = 0; i < result.columnNames.size(); i++) {
            if (i > 0) header.append('\t');
            header.append(result.columnNames.get(i));
        }
        System.out.println(header.toString());

        for (int rowIndex = 0; rowIndex < result.rows.size(); rowIndex++) {
            Object[] row = result.rows.get(rowIndex);
            StringBuilder line = new StringBuilder();
            for (int columnIndex = 0; columnIndex < row.length; columnIndex++) {
                if (columnIndex > 0) line.append('\t');
                line.append(row[columnIndex]);
            }
            System.out.println((rowIndex + 1) + ".\t" + line.toString());
        }
        return false;
    }
}
