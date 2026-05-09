package com.hubery.byd.auto.rule;

import android.content.Context;
import android.util.Log;

import com.hubery.byd.auto.sdk.BYDAutoAcDevice;
import com.hubery.byd.auto.service.BYDCoreService;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

public class RuleEngine {
    private static final String TAG = "RuleEngine";
    private List<Rule> mRules = new ArrayList<>();

    public static class Rule {
        public String id;
        public String name;
        public boolean enabled;
        public List<Condition> conditions = new ArrayList<>();
        public List<Action> actions = new ArrayList<>();
    }

    public void addRule(Rule rule) {
        mRules.add(rule);
    }

    public void checkAndExecute(Context context, String field, String actualValue) {
        for (Rule rule : mRules) {
            if (!rule.enabled) continue;
            boolean allMatch = true;
            for (Condition c : rule.conditions) {
                if (c.field.equals(field)) {
                    if (!c.evaluate(actualValue)) {
                        allMatch = false;
                        break;
                    }
                }
            }
            if (allMatch) {
                executeActions(context, rule.actions);
            }
        }
    }

    private void executeActions(Context context, List<Action> actions) {
        BYDAutoAcDevice ac = BYDCoreService.acDevice;
        for (Action action : actions) {
            Log.d(TAG, "Executing action: " + action.type);
            switch (action.type) {
                case "ac_start":
                    if (ac != null) ac.start();
                    break;
                case "ac_stop":
                    if (ac != null) ac.stop();
                    break;
                case "ac_set_temp":
                    try {
                        JSONObject obj = new JSONObject(action.params);
                        int type = obj.optInt("type", 0);
                        int value = obj.optInt("value", 240);
                        if (ac != null) ac.setAcTemperature(type, value, 0, 0);
                    } catch (JSONException e) {}
                    break;
                case "ac_set_cycle":
                    try {
                        JSONObject obj = new JSONObject(action.params);
                        int mode = obj.optInt("mode", BYDAutoAcDevice.AC_CYCLEMODE_INLOOP);
                        if (ac != null) ac.setAcCycleMode(mode);
                    } catch (JSONException e) {}
                    break;
            }
        }
    }

    public List<Rule> getRules() {
        return mRules;
    }
}
