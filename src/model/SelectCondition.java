package model;
//SelectCondition.java Cover the condition of select statement, including left attribute, operator, right value, and connector
public class SelectCondition {
    public final String leftAttribute; //the attribute on the left side of the condition
    public final String operator;
    public final Object rightValue;  //the value on the right side of the condition called value because it can be an attribute or a constant
    public final boolean rightIsAttribute; //true if rightValue is an attribute, false if rightValue is a constant
    public final String connector; //AND, OR, or null if this is the last condition

    public SelectCondition(String leftAttribute, String operator, Object rightValue, boolean rightIsAttribute, String connector) {
        this.leftAttribute = leftAttribute;
        this.operator = operator;
        this.rightValue = rightValue;
        this.rightIsAttribute = rightIsAttribute;
        this.connector = connector;
    }
}
