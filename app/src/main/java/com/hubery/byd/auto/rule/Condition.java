package com.hubery.byd.auto.rule;

public class Condition {
    public String field;     // "acTemp", "speed", "powerLevel", "doorState"
    public String operator;  // ">", "<", "==", "!="
    public String value;     // 目标值

    public Condition(String field, String operator, String value) {
        this.field = field;
        this.operator = operator;
        this.value = value;
    }

    public boolean evaluate(String actualValue) {
        try {
            int actual = Integer.parseInt(actualValue);
            int target = Integer.parseInt(value);
            switch (operator) {
                case ">": return actual > target;
                case "<": return actual < target;
                case "==": return actual == target;
                case "!=": return actual != target;
                case ">=": return actual >= target;
                case "<=": return actual <= target;
            }
        } catch (NumberFormatException e) {
            switch (operator) {
                case "==": return actualValue.equals(value);
                case "!=": return !actualValue.equals(value);
            }
        }
        return false;
    }
}
