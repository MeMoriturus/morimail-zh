package io.github.memoriturus.morimail;

import android.app.Activity;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

public class SettingsActivity extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ServerConfig.init(this);
        final SharedPreferences sp = getSharedPreferences("settings", MODE_PRIVATE);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        int pad = Ui.dp(this, 22);
        root.setPadding(pad, pad, pad, pad);

        TextView title = Ui.label(this, "⚙ 设置", 24, Ui.ACCENT_DARK, true);
        root.addView(title);

        TextView srvLabel = Ui.label(this, "服务器（自己的邮局填在这里）", 15, Ui.TEXT, true);
        LinearLayout.LayoutParams s0 = new LinearLayout.LayoutParams(-1, -2);
        s0.topMargin = Ui.dp(this, 24);
        root.addView(srvLabel, s0);

        final EditText hostField = new EditText(this);
        hostField.setText(ServerConfig.host(this));
        hostField.setHint("服务器地址，如 mail.example.com");
        hostField.setSingleLine(true);
        hostField.setTextSize(16);
        root.addView(hostField);

        final EditText imapField = new EditText(this);
        imapField.setText(String.valueOf(ServerConfig.imapPort(this)));
        imapField.setHint("IMAP 端口（SSL）");
        imapField.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        imapField.setSingleLine(true);
        imapField.setTextSize(16);
        root.addView(imapField);

        final EditText smtpField = new EditText(this);
        smtpField.setText(String.valueOf(ServerConfig.smtpPort(this)));
        smtpField.setHint("SMTP 端口（STARTTLS）");
        smtpField.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        smtpField.setSingleLine(true);
        smtpField.setTextSize(16);
        root.addView(smtpField);

        final EditText adminField = new EditText(this);
        adminField.setText(ServerConfig.adminUrl(this));
        adminField.setHint("后台地址（可选，https 开头）");
        adminField.setSingleLine(true);
        adminField.setTextSize(16);
        root.addView(adminField);

        Button srvBtn = Ui.accentButton(this, "保存服务器设置");
        LinearLayout.LayoutParams sbP = new LinearLayout.LayoutParams(-1, -2);
        sbP.topMargin = Ui.dp(this, 12);
        root.addView(srvBtn, sbP);
        srvBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                String err = ServerConfig.save(SettingsActivity.this,
                        hostField.getText().toString(),
                        parsePort(imapField.getText().toString()),
                        parsePort(smtpField.getText().toString()),
                        adminField.getText().toString());
                Toast.makeText(SettingsActivity.this,
                        err == null ? "服务器设置存好啦" : err, Toast.LENGTH_LONG).show();
            }
        });

        TextView sigLabel = Ui.label(this, "邮件签名（写信时自动添在最后）", 15, Ui.TEXT, true);
        LinearLayout.LayoutParams l1 = new LinearLayout.LayoutParams(-1, -2);
        l1.topMargin = Ui.dp(this, 24);
        root.addView(sigLabel, l1);

        final EditText sigField = new EditText(this);
        sigField.setText(sp.getString("signature", ""));
        sigField.setHint("比如：小明");
        sigField.setTextSize(16);
        sigField.setMinLines(2);
        root.addView(sigField);

        TextView nLabel = Ui.label(this, "新信提醒（每 15 分钟悄悄看一眼收件箱）", 15, Ui.TEXT, true);
        LinearLayout.LayoutParams l2 = new LinearLayout.LayoutParams(-1, -2);
        l2.topMargin = Ui.dp(this, 24);
        root.addView(nLabel, l2);

        final Switch notifySwitch = new Switch(this);
        notifySwitch.setText("有新信时提醒我");
        notifySwitch.setTextSize(16);
        notifySwitch.setChecked(sp.getBoolean("notify", true));
        root.addView(notifySwitch);
        notifySwitch.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(CompoundButton b, boolean checked) {
                sp.edit().putBoolean("notify", checked).apply();
                if (checked) {
                    NotifyScheduler.schedule(SettingsActivity.this);
                    Toast.makeText(SettingsActivity.this, "提醒开好啦", Toast.LENGTH_SHORT).show();
                } else {
                    NotifyScheduler.cancel(SettingsActivity.this);
                    Toast.makeText(SettingsActivity.this, "提醒关掉啦，安安静静", Toast.LENGTH_SHORT).show();
                }
            }
        });

        Button saveBtn = Ui.accentButton(this, "保存签名");
        LinearLayout.LayoutParams bP = new LinearLayout.LayoutParams(-1, -2);
        bP.topMargin = Ui.dp(this, 28);
        root.addView(saveBtn, bP);
        saveBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                sp.edit().putString("signature", sigField.getText().toString()).apply();
                Toast.makeText(SettingsActivity.this, "存好啦", Toast.LENGTH_SHORT).show();
                finish();
            }
        });

        TextView about = Ui.label(this, "MoriMail v2.5.1 · io.github.memoriturus.morimail\n邮局：" + ServerConfig.host(this) + "（IMAP " + ServerConfig.imapPort(this) + " / SMTP " + ServerConfig.smtpPort(this) + "）\n密码只加密存在这台手机里。", 13, Ui.MUTED, false);
        LinearLayout.LayoutParams aP = new LinearLayout.LayoutParams(-1, -2);
        aP.topMargin = Ui.dp(this, 30);
        root.addView(about, aP);

        android.widget.ScrollView scroll = new android.widget.ScrollView(this);
        scroll.addView(root);
        setContentView(scroll);
    }
    private static int parsePort(String s) {
        try { return Integer.parseInt(s.trim()); } catch (Exception e) { return -1; }
    }

}
