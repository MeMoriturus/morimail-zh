package io.github.memoriturus.morimail;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

public class LoginActivity extends Activity {
    private EditText emailField;
    private EditText pwField;
    private TextView status;
    private Button loginBtn;
    private TextView sub;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ServerConfig.init(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        int pad = Ui.dp(this, 28);
        root.setPadding(pad, Ui.dp(this, 64), pad, pad);

        TextView title = Ui.label(this, "MoriMail", 30, Ui.ACCENT_DARK, true);
        title.setGravity(Gravity.CENTER);
        root.addView(title);

        sub = Ui.label(this, ServerConfig.host(this) + " · 只属于你的小邮局", 14, Ui.MUTED, false);
        sub.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams subP = new LinearLayout.LayoutParams(-1, -2);
        subP.topMargin = Ui.dp(this, 8);
        subP.bottomMargin = Ui.dp(this, 36);
        root.addView(sub, subP);

        emailField = new EditText(this);
        emailField.setHint("邮箱地址，如 you@example.com");
        emailField.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        emailField.setSingleLine(true);
        emailField.setTextSize(17);
        root.addView(emailField, new LinearLayout.LayoutParams(-1, -2));

        pwField = new EditText(this);
        pwField.setHint("邮箱密码");
        pwField.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        pwField.setSingleLine(true);
        pwField.setTextSize(17);
        LinearLayout.LayoutParams pwP = new LinearLayout.LayoutParams(-1, -2);
        pwP.topMargin = Ui.dp(this, 14);
        root.addView(pwField, pwP);

        loginBtn = Ui.accentButton(this, "登 录");
        LinearLayout.LayoutParams btnP = new LinearLayout.LayoutParams(-1, -2);
        btnP.topMargin = Ui.dp(this, 28);
        root.addView(loginBtn, btnP);

        status = Ui.label(this, "", 14, Ui.MUTED, false);
        status.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams stP = new LinearLayout.LayoutParams(-1, -2);
        stP.topMargin = Ui.dp(this, 18);
        root.addView(status, stP);

        TextView note = Ui.label(this, "密码只加密锁在这台手机里，不会上传到任何地方。", 12, Ui.MUTED, false);
        note.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams nP = new LinearLayout.LayoutParams(-1, -2);
        nP.topMargin = Ui.dp(this, 30);
        root.addView(note, nP);

        Button srvBtn = Ui.softButton(this, "服务器设置");
        LinearLayout.LayoutParams srvP = new LinearLayout.LayoutParams(-1, -2);
        srvP.topMargin = Ui.dp(this, 16);
        root.addView(srvBtn, srvP);
        srvBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                startActivity(new Intent(LoginActivity.this, SettingsActivity.class));
            }
        });

        setContentView(root);

        loginBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { doLogin(); }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        ServerConfig.init(this);
        if (sub != null) sub.setText(ServerConfig.host(this) + " · 只属于你的小邮局");
    }

    private void doLogin() {
        final String email = emailField.getText().toString().trim();
        final String pw = pwField.getText().toString();
        if (email.length() == 0 || pw.length() == 0) {
            Toast.makeText(this, "邮箱和密码都要填呀", Toast.LENGTH_SHORT).show();
            return;
        }
        loginBtn.setEnabled(false);
        status.setText("正在敲邮局的门…");
        Bg.run(new Bg.Work<Object>() {
            public Object run() throws Exception {
                MailClient.testConnection(email, pw);
                return null;
            }
        }, new Bg.Done<Object>() {
            public void ok(Object o) {
                try {
                    SecureStore.save(LoginActivity.this, email, pw);
                } catch (Exception e) {
                    fail(e);
                    return;
                }
                startActivity(new Intent(LoginActivity.this, MainActivity.class));
                finish();
            }
            public void fail(Exception e) {
                loginBtn.setEnabled(true);
                status.setText("没登进去：" + friendly(e));
            }
        });
    }

    static String friendly(Exception e) {
        String m = e.getMessage() == null ? e.toString() : e.getMessage();
        if (m.contains("AuthenticationFailed") || m.contains("AUTHENTICATIONFAILED") || m.contains("Login failed")) {
            return "邮箱或密码不对，再检查一下下";
        }
        if (m.contains("UnknownHost") || m.contains("Unable to resolve")) return "找不到邮局，看看网络";
        if (m.contains("ConnectException") || m.contains("SocketTimeout") || m.contains("timed out")) return "连不上邮局，网络好像不太稳";
        return m;
    }
}
