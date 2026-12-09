package model;

/** Stores a column's name, data type, and primary-key flag. */
public class ColumnDefinition {
    public final String name;
    public final String type;
    public final boolean primaryKey;

    public ColumnDefinition(String name, String type, boolean primaryKey) {
        this.name = name;
        this.type = type;
        this.primaryKey = primaryKey;
    }
}
