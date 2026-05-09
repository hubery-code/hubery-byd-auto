package com.hubery.byd.auto.rule;

public class Event {
    public String type;      // "temperature", "speed", "power", "time"
    public String condition; // ">", "<", "==", "changed"
    public int value;
    public String actionId;  // 触发后执行的动作ID

    public Event(String type, String condition, int value, String actionId) {
        this.type = type;
        this.condition = condition;
        this.value = value;
        this.actionId = actionId;
    }
}
