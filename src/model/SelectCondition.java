package model;

/** Stores one comparison from a query's WHERE clause. */
public class SelectCondition {
    public final String leftAttribute;
    public final String operator;
    public final Object rightValue;
    public final boolean rightIsAttribute;
    public final String connector;

    public SelectCondition(String leftAttribute, String operator, Object rightValue, boolean rightIsAttribute, String connector) {
        this.leftAttribute = leftAttribute;
        this.operator = operator;
        this.rightValue = rightValue;
        this.rightIsAttribute = rightIsAttribute;
        this.connector = connector;
    }
}
