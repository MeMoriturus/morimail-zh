package io.github.memoriturus.morimail;

import android.app.Activity;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

public class ComposeActivity extends Activity {
    private static final int REQ_PICK = 77;
    private EditText toField;
    private EditText subjectField;
    private EditText bodyField;
    private Button sendBtn;
    private Button attachBtn;
    private TextView attachInfo;
    private List<MailClient.AttachData> attachments = new ArrayList<MailClient.AttachData>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ServerConfig.init(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        int pad = Ui.dp(this, 18);
        root.setPadding(pad, pad, pad, pad);

        toField = field("收件人邮箱");
        toField.setId(1001);
        if (savedInstanceState == null) toField.setText(strExtra("to"));
        root.addView(toField);

        subjectField = field("主题");
        subjectField.setId(1002);
        if (savedInstanceState == null) subjectField.setText(strExtra("subject"));
        LinearLayout.LayoutParams sP = new LinearLayout.LayoutParams(-1, -2);
        sP.topMargin = Ui.dp(this, 10);
        root.addView(subjectField, sP);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams brP = new LinearLayout.LayoutParams(-1, -2);
        brP.topMargin = Ui.dp(this, 10);
        attachBtn = Ui.softButton(this, "📎 加附件");
        attachBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { pickFiles(); }
        });
        btnRow.addView(attachBtn);
        Button draftBtn = Ui.softButton(this, "存草稿");
        LinearLayout.LayoutParams drP = new LinearLayout.LayoutParams(-2, -2);
        drP.leftMargin = Ui.dp(this, 8);
        btnRow.addView(draftBtn, drP);
        draftBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { doDraft(); }
        });
        root.addView(btnRow, brP);

        attachInfo = Ui.label(this, "", 13, Ui.MUTED, false);
        root.addView(attachInfo);

        bodyField = new EditText(this);
        bodyField.setId(1003);
        bodyField.setHint("写点什么…");
        bodyField.setTextSize(16);
        bodyField.setGravity(Gravity.TOP | Gravity.LEFT);
        // 有固定 id 后旋转/重建能恢复已输入的文字；恢复时不再塞预填和签名
        if (savedInstanceState == null) {
            String prefill = strExtra("body");
            String sig = getSharedPreferences("settings", MODE_PRIVATE).getString("signature", "");
            // 草稿正文里已经带签名时不再重复加
            if (sig != null && sig.trim().length() > 0
                    && !prefill.trim().endsWith(sig.trim())) {
                prefill = prefill + "\n\n--\n" + sig;
            }
            bodyField.setText(prefill);
            bodyField.setSelection(0);
        }
        ScrollView scroll = new ScrollView(this);
        scroll.addView(bodyField, new ScrollView.LayoutParams(-1, -2));
        LinearLayout.LayoutParams scP = new LinearLayout.LayoutParams(-1, 0, 1f);
        scP.topMargin = Ui.dp(this, 10);
        root.addView(scroll, scP);

        sendBtn = Ui.accentButton(this, "发 送 ✉");
        LinearLayout.LayoutParams bP = new LinearLayout.LayoutParams(-1, -2);
        bP.topMargin = Ui.dp(this, 12);
        root.addView(sendBtn, bP);

        setContentView(root);
        sendBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { doSend(); }
        });
    }

    private String strExtra(String key) {
        String v = getIntent().getStringExtra(key);
        return v == null ? "" : v;
    }

    private EditText field(String hint) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setSingleLine(true);
        e.setTextSize(17);
        return e;
    }

    private void pickFiles() {
        Intent it = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        it.setType("*/*");
        it.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        it.addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(it, REQ_PICK);
    }

    @Override
    protected void onActivityResult(int req, int result, Intent data) {
        super.onActivityResult(req, result, data);
        if (req != REQ_PICK || result != RESULT_OK || data == null) return;
        List<Uri> uris = new ArrayList<Uri>();
        if (data.getClipData() != null) {
            for (int i = 0; i < data.getClipData().getItemCount(); i++) {
                uris.add(data.getClipData().getItemAt(i).getUri());
            }
        } else if (data.getData() != null) {
            uris.add(data.getData());
        }
        Toast.makeText(this, "正在读附件…", Toast.LENGTH_SHORT).show();
        // 一批文件在一个后台任务里顺序读，总量一路累加，15MB 上限不会被并发绕过；
        // 读的时候禁用加附件按钮，两批不会同时跑；总量在主线程先算好，后台不再碰附件列表
        attachBtn.setEnabled(false);
        long have = 0;
        for (MailClient.AttachData a : attachments) have += a.data.length;
        final long initialTotal = have;
        final List<Uri> picked = uris;
        final List<String> errors = new ArrayList<String>();
        Bg.run(new Bg.Work<List<MailClient.AttachData>>() {
            public List<MailClient.AttachData> run() throws Exception {
                List<MailClient.AttachData> out = new ArrayList<MailClient.AttachData>();
                long total = initialTotal;
                for (Uri uri : picked) {
                    try {
                        MailClient.AttachData a = readAttachment(uri, total);
                        out.add(a);
                        total += a.data.length;
                    } catch (Exception e) {
                        errors.add(String.valueOf(e.getMessage()));
                    }
                }
                return out;
            }
        }, new Bg.Done<List<MailClient.AttachData>>() {
            public void ok(List<MailClient.AttachData> list) {
                attachBtn.setEnabled(true);
                // 回到主线程再核一遍总量
                long cur = 0;
                for (MailClient.AttachData a : attachments) cur += a.data.length;
                for (MailClient.AttachData a : list) {
                    if (cur + a.data.length > MAX_TOTAL_BYTES) {
                        errors.add(a.name + " 加上就超过 15MB 总上限啦");
                    } else {
                        attachments.add(a);
                        cur += a.data.length;
                    }
                }
                refreshAttachInfo();
                if (!errors.isEmpty()) {
                    Toast.makeText(ComposeActivity.this, "这个附件没加上：" + errors.get(0), Toast.LENGTH_LONG).show();
                }
            }
            public void fail(Exception e) {
                attachBtn.setEnabled(true);
                Toast.makeText(ComposeActivity.this, "附件没加上：" + e.getMessage(), Toast.LENGTH_LONG).show();
            }
        });
    }

    private static final long MAX_TOTAL_BYTES = 15 * 1024 * 1024;

    private MailClient.AttachData readAttachment(Uri uri, long alreadyHave) throws Exception {
        String name = "attachment";
        String mime = getContentResolver().getType(uri);
        Cursor cur = getContentResolver().query(uri, null, null, null, null);
        if (cur != null) {
            int ni = cur.getColumnIndex(OpenableColumns.DISPLAY_NAME);
            if (cur.moveToFirst() && ni >= 0) {
                String n = cur.getString(ni);
                if (n != null) name = n;
            }
            cur.close();
        }
        InputStream in = getContentResolver().openInputStream(uri);
        if (in == null) throw new Exception("打不开这个文件");
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        try {
            while ((n = in.read(buf)) > 0) {
                if (alreadyHave + bos.size() + n > MAX_TOTAL_BYTES) {
                    throw new Exception(name + " 加上就超过 15MB 总上限啦");
                }
                bos.write(buf, 0, n);
            }
        } finally { in.close(); }
        MailClient.AttachData a = new MailClient.AttachData();
        a.name = name;
        a.mime = mime;
        a.data = bos.toByteArray();
        return a;
    }

    private void refreshAttachInfo() {
        if (attachments.isEmpty()) { attachInfo.setText(""); return; }
        StringBuilder sb = new StringBuilder("已加附件：");
        long total = 0;
        for (int i = 0; i < attachments.size(); i++) {
            if (i > 0) sb.append("、");
            sb.append(attachments.get(i).name);
            total += attachments.get(i).data.length;
        }
        sb.append("（共 ").append(total / 1024).append(" KB，点发送就会带上）");
        attachInfo.setText(sb.toString());
    }

    private String email() { return SecureStore.getEmail(this); }
    private String pw() {
        try { return SecureStore.getPassword(this); } catch (Exception e) { return ""; }
    }

    private void doSend() {
        final String to = toField.getText().toString().trim();
        final String subject = subjectField.getText().toString();
        final String body = bodyField.getText().toString();
        if (to.length() == 0 || !to.contains("@")) {
            Toast.makeText(this, "收件人邮箱好像没写对", Toast.LENGTH_SHORT).show();
            return;
        }
        final List<MailClient.AttachData> atts = new ArrayList<MailClient.AttachData>(attachments);
        sendBtn.setEnabled(false);
        sendBtn.setText("正在寄出…");
        Bg.run(new Bg.Work<Object>() {
            public Object run() throws Exception {
                MailClient.send(email(), pw(), to, "", subject, body, atts.isEmpty() ? null : atts);
                return null;
            }
        }, new Bg.Done<Object>() {
            public void ok(Object o) {
                Toast.makeText(ComposeActivity.this, "寄出去啦 💌", Toast.LENGTH_SHORT).show();
                finish();
            }
            public void fail(Exception e) {
                sendBtn.setEnabled(true);
                sendBtn.setText("发 送 ✉");
                Toast.makeText(ComposeActivity.this, "没寄出去：" + LoginActivity.friendly(e), Toast.LENGTH_LONG).show();
            }
        });
    }

    private void doDraft() {
        final String to = toField.getText().toString().trim();
        final String subject = subjectField.getText().toString();
        final String body = bodyField.getText().toString();
        Bg.run(new Bg.Work<Object>() {
            public Object run() throws Exception {
                MailClient.saveDraft(email(), pw(), to, subject, body);
                return null;
            }
        }, new Bg.Done<Object>() {
            public void ok(Object o) {
                Toast.makeText(ComposeActivity.this, "存进草稿箱啦 🌿", Toast.LENGTH_SHORT).show();
                finish();
            }
            public void fail(Exception e) {
                Toast.makeText(ComposeActivity.this, "草稿没存上：" + LoginActivity.friendly(e), Toast.LENGTH_LONG).show();
            }
        });
    }
}
