package operations;

import model.SelectCondition;
import storage.DatabaseEngine;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Runs a SELECT query or aggregate and prints the result as a table. */
public class Select implements Command {
    private final List<String> tableNames;
    private final List<String> columns;
    private final List<SelectCondition> conditions;
    private final String aggregateFunction;
    private final String aggregateAttribute;

    public Select(String tableName, List<String> columns) {
        List<String> names = new ArrayList<String>();
        names.add(tableName);
        this.tableNames = Collections.unmodifiableList(names);
        this.columns = Collections.unmodifiableList(new ArrayList<String>(columns));
        this.conditions = Collections.emptyList();
        this.aggregateFunction = null;
        this.aggregateAttribute = null;
    }

    public Select(List<String> tableNames, List<String> columns,
                  List<SelectCondition> conditions) {
        this.tableNames = Collections.unmodifiableList(new ArrayList<String>(tableNames));
        this.columns = Collections.unmodifiableList(new ArrayList<String>(columns));
        this.conditions = Collections.unmodifiableList(
                new ArrayList<SelectCondition>(conditions));
        this.aggregateFunction = null;
        this.aggregateAttribute = null;
    }

    public Select(List<String> tableNames, List<String> columns,
                  List<SelectCondition> conditions,
                  String aggregateFunction, String aggregateAttribute) {
        this.tableNames = Collections.unmodifiableList(new ArrayList<String>(tableNames));
        this.columns = Collections.unmodifiableList(new ArrayList<String>(columns));
        this.conditions = Collections.unmodifiableList(
                new ArrayList<SelectCondition>(conditions));
        this.aggregateFunction = aggregateFunction;
        this.aggregateAttribute = aggregateAttribute;
    }

    @Override
    public boolean execute(DatabaseEngine database) throws IOException {
        if (aggregateFunction != null) {
            DatabaseEngine.QueryResult result = database.aggregate(
                    aggregateFunction, aggregateAttribute, tableNames, conditions);
            printResult(result);
            return false;
        }
        DatabaseEngine.QueryResult result = database.select(tableNames, columns, conditions);
        printResult(result);
        return false;
    }

    private void printResult(DatabaseEngine.QueryResult result) {
        if (result.rows.isEmpty()) {
            System.out.println("Nothing found");
            return;
        }

        List<List<String>> table = new ArrayList<List<String>>();
        List<String> header = new ArrayList<String>();
        header.add("#");
        header.addAll(result.columnNames);
        table.add(header);

        int[] widths = new int[header.size()];
        for (int columnIndex = 0; columnIndex < header.size(); columnIndex++) {
            widths[columnIndex] = header.get(columnIndex).length();
        }

        for (int rowIndex = 0; rowIndex < result.rows.size(); rowIndex++) {
            Object[] row = result.rows.get(rowIndex);
            List<String> cells = new ArrayList<String>();
            cells.add(Integer.toString(rowIndex + 1));
            for (Object value : row) {
                cells.add(display(value));
            }
            for (int columnIndex = 0; columnIndex < cells.size(); columnIndex++) {
                widths[columnIndex] = Math.max(widths[columnIndex], cells.get(columnIndex).length());
            }
            table.add(cells);
        }

        printBorder(widths);
        for (int rowIndex = 0; rowIndex < table.size(); rowIndex++) {
            printRow(table.get(rowIndex), widths);
            if (rowIndex == 0) printBorder(widths);
        }
        printBorder(widths);
    }

    private String display(Object value) {
        return String.valueOf(value)
                .replace('\n', ' ')
                .replace('\r', ' ')
                .replace('\t', ' ');
    }

    private void printBorder(int[] widths) {
        StringBuilder border = new StringBuilder();
        for (int width : widths) {
            border.append('+');
            for (int i = 0; i < width + 2; i++) border.append('-');
        }
        border.append('+');
        System.out.println(border);
    }

    private void printRow(List<String> cells, int[] widths) {
        StringBuilder row = new StringBuilder();
        for (int i = 0; i < cells.size(); i++) {
            row.append("| ").append(cells.get(i));
            for (int padding = cells.get(i).length(); padding < widths[i]; padding++) {
                row.append(' ');
            }
            row.append(' ');
        }
        row.append('|');
        System.out.println(row);
    }
}
