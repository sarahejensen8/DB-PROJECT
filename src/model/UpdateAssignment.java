package model;

/** Stores one column name and its new value from an UPDATE command. */
public class UpdateAssignment {
    public final String attributeName;
    public final Object value;

    public UpdateAssignment(String attributeName, Object value) {
        this.attributeName = attributeName;
        this.value = value;
    }
}
