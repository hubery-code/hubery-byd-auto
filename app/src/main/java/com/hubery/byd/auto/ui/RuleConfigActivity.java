package com.hubery.byd.auto.ui;

import android.os.Bundle;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.hubery.byd.auto.rule.Action;
import com.hubery.byd.auto.rule.Condition;
import com.hubery.byd.auto.rule.RuleEngine;

public class RuleConfigActivity extends BaseActivity {
    private RuleEngine mEngine = new RuleEngine();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ScrollView scroll = new ScrollView(this);
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(32, 32, 32, 32);
        scroll.addView(layout);
        setContentView(scroll);

        TextView title = new TextView(this);
        title.setText("规则引擎（示例）");
        title.setTextSize(20);
        layout.addView(title);

        addButton(layout, "添加示例规则: 温度>30度→开空调", () -> {
            RuleEngine.Rule rule = new RuleEngine.Rule();
            rule.id = "rule_1";
            rule.name = "高温自动开空调";
            rule.enabled = true;
            rule.conditions.add(new Condition("acTemp", ">", "300"));
            rule.actions.add(new Action("act_1", "ac_start", "", "{}"));
            mEngine.addRule(rule);
            Toast.makeText(this, "规则已添加", Toast.LENGTH_SHORT).show();
        });

        addButton(layout, "手动触发检测", () -> {
            mEngine.checkAndExecute(this, "acTemp", "350");
            Toast.makeText(this, "检测完成", Toast.LENGTH_SHORT).show();
        });
    }

    private void addButton(LinearLayout layout, String text, Runnable action) {
        Button btn = new Button(this);
        btn.setText(text);
        btn.setOnClickListener(v -> action.run());
        layout.addView(btn);
    }
}
