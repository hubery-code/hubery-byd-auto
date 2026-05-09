package com.hubery.byd.auto.rule;

public class Action {
    public String id;
    public String type;      // "ac_start", "ac_stop", "ac_set_temp", "window_open", "lock_door"
    public String target;    // 目标设备/区域
    public String params;    // 参数（JSON格式）

    public Action(String id, String type, String target, String params) {
        this.id = id;
        this.type = type;
        this.target = target;
        this.params = params;
    }
}
