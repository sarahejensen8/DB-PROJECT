package model;

/** One AttrName = Constant assignment in an UPDATE statement. */
public class UpdateAssignment {
    public final String attributeName;
    public final Object value;

    public UpdateAssignment(String attributeName, Object value) {
        this.attributeName = attributeName;
        this.value = value;
    }
}
