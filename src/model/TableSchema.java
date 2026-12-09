package model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Stores a table's name and columns in their defined order. */
public class TableSchema {
    public final String name;
    public final List<ColumnDefinition> columns;

    public TableSchema(String name, List<ColumnDefinition> columns) {
        this.name = name;
        this.columns = Collections.unmodifiableList(new ArrayList<ColumnDefinition>(columns));
    }
}
