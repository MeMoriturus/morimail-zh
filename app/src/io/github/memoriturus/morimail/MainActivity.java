package io.github.memoriturus.morimail;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public class MainActivity extends Activity {
    private String email;
    private String pw;
    private String currentFolder = "INBOX";
    private List<MailClient.FolderInfo> folders = new ArrayList<MailClient.FolderInfo>();
    private List<MailClient.MsgSummary> messages = new ArrayList<MailClient.MsgSummary>();
    private Set<Long> selected = new HashSet<Long>();
    private boolean searching = false;
    private String searchQuery = "";

    private TextView titleView;
    private TextView status;
    private Button folderBtn;
    private LinearLayout searchBar;
    private EditText searchField;
    private LinearLayout selectBar;
    private TextView selectInfo;
    private MsgAdapter adapter;
    private boolean firstResume = true;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ServerConfig.init(this);
        if (!SecureStore.hasAccount(this)) {
            startActivity(new Intent(this, LoginActivity.class));
            finish();
            return;
        }
        loadCreds();

        FrameLayout frame = new FrameLayout(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);

        // ---------- 顶栏 ----------
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(Ui.ACCENT);
        bar.setPadding(Ui.dp(this, 14), Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10));

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titleView = Ui.label(this, "MoriMail", 19, Color.WHITE, true);
        titles.addView(titleView);
        TextView acct = Ui.label(this, email, 12, Color.rgb(204, 204, 204), false);
        titles.addView(acct);
        bar.addView(titles, new LinearLayout.LayoutParams(0, -2, 1f));

        Button searchBtn = topButton("🔍");
        searchBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                searchBar.setVisibility(searchBar.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE);
                if (searchBar.getVisibility() == View.VISIBLE) searchField.requestFocus();
            }
        });
        bar.addView(searchBtn);
        Button refreshBtn = topButton("⟳");
        refreshBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { exitSearchIfAny(); loadMessages(); loadFolders(); }
        });
        bar.addView(refreshBtn);
        Button menuBtn = topButton("⋯");
        menuBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { showMenu(); }
        });
        bar.addView(menuBtn);
        root.addView(bar);

        // ---------- 文件夹行 ----------
        LinearLayout folderRow = new LinearLayout(this);
        folderRow.setOrientation(LinearLayout.HORIZONTAL);
        folderRow.setGravity(Gravity.CENTER_VERTICAL);
        folderRow.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 2));
        folderBtn = Ui.softButton(this, "📥 收件箱 ▾");
        folderBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { showFolders(); }
        });
        folderRow.addView(folderBtn, new LinearLayout.LayoutParams(0, -2, 1f));
        root.addView(folderRow);

        // ---------- 搜索栏 ----------
        searchBar = new LinearLayout(this);
        searchBar.setOrientation(LinearLayout.HORIZONTAL);
        searchBar.setGravity(Gravity.CENTER_VERTICAL);
        searchBar.setPadding(Ui.dp(this, 12), Ui.dp(this, 4), Ui.dp(this, 12), Ui.dp(this, 4));
        searchBar.setVisibility(View.GONE);
        searchField = new EditText(this);
        searchField.setHint("搜主题、发件人或正文…");
        searchField.setSingleLine(true);
        searchField.setTextSize(16);
        searchField.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        searchField.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            public boolean onEditorAction(TextView v, int actionId, KeyEvent e) {
                if (actionId == EditorInfo.IME_ACTION_SEARCH) { doSearch(); return true; }
                return false;
            }
        });
        searchBar.addView(searchField, new LinearLayout.LayoutParams(0, -2, 1f));
        Button goBtn = Ui.softButton(this, "搜索");
        goBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { doSearch(); }
        });
        searchBar.addView(goBtn);
        root.addView(searchBar);

        // ---------- 多选操作栏 ----------
        selectBar = new LinearLayout(this);
        selectBar.setOrientation(LinearLayout.HORIZONTAL);
        selectBar.setGravity(Gravity.CENTER_VERTICAL);
        selectBar.setPadding(Ui.dp(this, 12), Ui.dp(this, 4), Ui.dp(this, 12), Ui.dp(this, 4));
        selectBar.setVisibility(View.GONE);
        selectInfo = Ui.label(this, "", 15, Ui.ACCENT_DARK, true);
        selectBar.addView(selectInfo, new LinearLayout.LayoutParams(0, -2, 1f));
        Button seenBtn = Ui.softButton(this, "标已读");
        seenBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { batchSeen(true); }
        });
        selectBar.addView(seenBtn);
        Button delBtn = Ui.softButton(this, "删除");
        LinearLayout.LayoutParams dP = new LinearLayout.LayoutParams(-2, -2);
        dP.leftMargin = Ui.dp(this, 8);
        selectBar.addView(delBtn, dP);
        delBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { batchDelete(); }
        });
        Button cancelBtn = Ui.softButton(this, "取消");
        LinearLayout.LayoutParams cP = new LinearLayout.LayoutParams(-2, -2);
        cP.leftMargin = Ui.dp(this, 8);
        selectBar.addView(cancelBtn, cP);
        cancelBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { clearSelection(); }
        });
        root.addView(selectBar);

        status = Ui.label(this, "正在打开信箱…", 13, Ui.MUTED, false);
        status.setGravity(Gravity.CENTER);
        status.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 2));
        root.addView(status);

        ListView list = new ListView(this);
        list.setDivider(null);
        adapter = new MsgAdapter();
        list.setAdapter(adapter);
        root.addView(list, new LinearLayout.LayoutParams(-1, 0, 1f));
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            public void onItemClick(AdapterView<?> parent, View view, int pos, long id) {
                MailClient.MsgSummary ms = messages.get(pos);
                if (!selected.isEmpty()) {
                    toggleSelect(ms.uid);
                    return;
                }
                Intent it = new Intent(MainActivity.this, ReadActivity.class);
                it.putExtra("folder", currentFolder);
                it.putExtra("uid", ms.uid);
                startActivity(it);
            }
        });
        list.setOnItemLongClickListener(new AdapterView.OnItemLongClickListener() {
            public boolean onItemLongClick(AdapterView<?> parent, View view, int pos, long id) {
                toggleSelect(messages.get(pos).uid);
                return true;
            }
        });

        frame.addView(root);

        // ---------- 写信悬浮按钮 ----------
        Button fab = Ui.fab(this, "✉");
        FrameLayout.LayoutParams fP = new FrameLayout.LayoutParams(Ui.dp(this, 60), Ui.dp(this, 60));
        fP.gravity = Gravity.BOTTOM | Gravity.RIGHT;
        fP.rightMargin = Ui.dp(this, 20);
        fP.bottomMargin = Ui.dp(this, 22);
        frame.addView(fab, fP);
        fab.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, ComposeActivity.class));
            }
        });

        setContentView(frame);

        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 5);
        }
        NotifyScheduler.schedule(this);
        loadFolders();
        loadMessages();
    }

    private Button topButton(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextColor(Color.WHITE);
        b.setTextSize(19);
        b.setBackgroundColor(Color.TRANSPARENT);
        b.setPadding(Ui.dp(this, 8), Ui.dp(this, 4), Ui.dp(this, 8), Ui.dp(this, 4));
        return b;
    }

    private void loadCreds() {
        email = SecureStore.getEmail(this);
        try { pw = SecureStore.getPassword(this); } catch (Exception e) { pw = ""; }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (adapter == null || !SecureStore.hasAccount(this)) return;
        String cur = SecureStore.getEmail(this);
        if (!cur.equals(email)) {
            loadCreds();
            recreate();
            return;
        }
        if (firstResume) { firstResume = false; return; }
        if (!searching) loadMessages();
    }

    private void showMenu() {
        final String[] items = {"📁 切换文件夹", "👤 账号管理", "🛠 管理后台", "⚙ 设置", "⟳ 刷新"};
        new AlertDialog.Builder(this).setTitle("MoriMail")
                .setItems(items, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        if (which == 0) showFolders();
                        else if (which == 1) showAccounts();
                        else if (which == 2) startActivity(new Intent(MainActivity.this, AdminActivity.class));
                        else if (which == 3) startActivity(new Intent(MainActivity.this, SettingsActivity.class));
                        else if (which == 4) { loadMessages(); loadFolders(); }
                    }
                }).show();
    }

    private void showAccounts() {
        final List<String> emails = SecureStore.listEmails(this);
        List<String> labels = new ArrayList<String>();
        for (String e : emails) labels.add((e.equals(email) ? "● " : "○ ") + e);
        labels.add("＋ 添加新账号");
        new AlertDialog.Builder(this).setTitle("账号管理")
                .setItems(labels.toArray(new String[0]), new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        if (which == emails.size()) {
                            startActivity(new Intent(MainActivity.this, LoginActivity.class));
                        } else if (!emails.get(which).equals(email)) {
                            SecureStore.setCurrent(MainActivity.this, emails.get(which));
                            recreate();
                        }
                    }
                })
                .setNegativeButton("移除当前账号", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        SecureStore.removeAccount(MainActivity.this, email);
                        if (!SecureStore.hasAccount(MainActivity.this)) {
                            startActivity(new Intent(MainActivity.this, LoginActivity.class));
                        }
                        finish();
                        if (SecureStore.hasAccount(MainActivity.this)) {
                            startActivity(new Intent(MainActivity.this, MainActivity.class));
                        }
                    }
                }).show();
    }

    private void showFolders() {
        if (folders.isEmpty()) { loadFolders(); Toast.makeText(this, "文件夹还在路上，再点一下", Toast.LENGTH_SHORT).show(); return; }
        final String[] names = new String[folders.size()];
        for (int i = 0; i < folders.size(); i++) {
            MailClient.FolderInfo fi = folders.get(i);
            names[i] = fi.display + (fi.unread > 0 ? "  (" + fi.unread + " 封未读)" : "");
        }
        new AlertDialog.Builder(this)
                .setTitle("我的文件夹")
                .setItems(names, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        currentFolder = folders.get(which).name;
                        folderBtn.setText("📥 " + folders.get(which).display + " ▾");
                        exitSearchIfAny();
                        clearSelection();
                        loadMessages();
                    }
                }).show();
    }

    private void exitSearchIfAny() {
        searching = false;
        searchQuery = "";
    }

    private void doSearch() {
        final String q = searchField.getText().toString().trim();
        if (q.length() == 0) return;
        searching = true;
        searchQuery = q;
        clearSelection();
        status.setText("正在搜「" + q + "」…");
        Bg.run(new Bg.Work<List<MailClient.MsgSummary>>() {
            public List<MailClient.MsgSummary> run() throws Exception {
                return MailClient.search(email, pw, currentFolder, q, 60);
            }
        }, new Bg.Done<List<MailClient.MsgSummary>>() {
            public void ok(List<MailClient.MsgSummary> list) {
                messages = list;
                adapter.notifyDataSetChanged();
                status.setText(list.isEmpty() ? "没搜到呢 🌿" : "搜到 " + list.size() + " 封（点刷新回到全部）");
            }
            public void fail(Exception e) {
                status.setText("搜索失败：" + LoginActivity.friendly(e));
            }
        });
    }

    private void loadFolders() {
        Bg.run(new Bg.Work<List<MailClient.FolderInfo>>() {
            public List<MailClient.FolderInfo> run() throws Exception {
                return MailClient.listFolders(email, pw);
            }
        }, new Bg.Done<List<MailClient.FolderInfo>>() {
            public void ok(List<MailClient.FolderInfo> list) { folders = list; }
            public void fail(Exception e) { }
        });
    }

    private void loadMessages() {
        if (adapter == null) return;
        status.setText("正在打开信箱…");
        final String folder = currentFolder;
        Bg.run(new Bg.Work<List<MailClient.MsgSummary>>() {
            public List<MailClient.MsgSummary> run() throws Exception {
                return MailClient.listMessages(email, pw, folder, 60);
            }
        }, new Bg.Done<List<MailClient.MsgSummary>>() {
            public void ok(List<MailClient.MsgSummary> list) {
                if (!folder.equals(currentFolder) || searching) return;
                messages = list;
                adapter.notifyDataSetChanged();
                status.setText(list.isEmpty() ? "这里空空的 🌿" : "共 " + list.size() + " 封 · " + email);
            }
            public void fail(Exception e) {
                if (!folder.equals(currentFolder) || searching) return;
                status.setText("打开失败：" + LoginActivity.friendly(e));
            }
        });
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == 5 && grantResults.length > 0
                && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            NotifyScheduler.schedule(this);
        }
    }

    // ---------- 多选 ----------
    private void toggleSelect(long uid) {
        if (selected.contains(uid)) selected.remove(uid); else selected.add(uid);
        updateSelectBar();
        adapter.notifyDataSetChanged();
    }

    private void clearSelection() {
        selected.clear();
        updateSelectBar();
        if (adapter != null) adapter.notifyDataSetChanged();
    }

    private void updateSelectBar() {
        if (selected.isEmpty()) {
            selectBar.setVisibility(View.GONE);
        } else {
            selectBar.setVisibility(View.VISIBLE);
            selectInfo.setText("已选 " + selected.size() + " 封");
        }
    }

    private void batchSeen(final boolean seen) {
        final List<Long> uids = new ArrayList<Long>(selected);
        Bg.run(new Bg.Work<Object>() {
            public Object run() throws Exception {
                MailClient.setSeenBatch(email, pw, currentFolder, uids, seen);
                return null;
            }
        }, new Bg.Done<Object>() {
            public void ok(Object o) {
                clearSelection();
                loadMessages();
                Toast.makeText(MainActivity.this, "好啦", Toast.LENGTH_SHORT).show();
            }
            public void fail(Exception e) {
                Toast.makeText(MainActivity.this, "没成功：" + LoginActivity.friendly(e), Toast.LENGTH_LONG).show();
            }
        });
    }

    private void batchDelete() {
        final List<Long> uids = new ArrayList<Long>(selected);
        new AlertDialog.Builder(this)
                .setMessage("把选中的 " + uids.size() + " 封删掉？")
                .setPositiveButton("删除", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        Bg.run(new Bg.Work<Boolean>() {
                            public Boolean run() throws Exception {
                                return MailClient.deleteMessages(email, pw, currentFolder, uids);
                            }
                        }, new Bg.Done<Boolean>() {
                            public void ok(Boolean permanent) {
                                clearSelection();
                                loadMessages();
                                Toast.makeText(MainActivity.this, permanent ? "彻底删掉啦" : "已移到垃圾箱", Toast.LENGTH_SHORT).show();
                            }
                            public void fail(Exception e) {
                                Toast.makeText(MainActivity.this, "删除失败：" + LoginActivity.friendly(e), Toast.LENGTH_LONG).show();
                            }
                        });
                    }
                })
                .setNegativeButton("再想想", null).show();
    }

    private void toggleStar(final MailClient.MsgSummary ms) {
        final boolean next = !ms.starred;
        Bg.run(new Bg.Work<Object>() {
            public Object run() throws Exception {
                MailClient.setFlag(email, pw, currentFolder, ms.uid, "star", next);
                return null;
            }
        }, new Bg.Done<Object>() {
            public void ok(Object o) {
                ms.starred = next;
                adapter.notifyDataSetChanged();
            }
            public void fail(Exception e) {
                Toast.makeText(MainActivity.this, "星标没成功：" + LoginActivity.friendly(e), Toast.LENGTH_SHORT).show();
            }
        });
    }

    private static String fmtDate(java.util.Date d) {
        if (d == null) return "";
        Calendar now = Calendar.getInstance();
        Calendar then = Calendar.getInstance();
        then.setTime(d);
        boolean sameDay = now.get(Calendar.YEAR) == then.get(Calendar.YEAR)
                && now.get(Calendar.DAY_OF_YEAR) == then.get(Calendar.DAY_OF_YEAR);
        if (sameDay) return new SimpleDateFormat("HH:mm", Locale.getDefault()).format(d);
        if (now.get(Calendar.YEAR) == then.get(Calendar.YEAR)) {
            return new SimpleDateFormat("M月d日", Locale.getDefault()).format(d);
        }
        return new SimpleDateFormat("yyyy/M/d", Locale.getDefault()).format(d);
    }

    class MsgAdapter extends BaseAdapter {
        public int getCount() { return messages.size(); }
        public Object getItem(int pos) { return messages.get(pos); }
        public long getItemId(int pos) { return messages.get(pos).uid; }

        /** 列表行复用：只在 convertView 为空时造一次行，之后只刷新文字与状态。 */
        class RowHolder {
            LinearLayout row;
            TextView avatar;
            TextView from;
            TextView date;
            TextView subj;
            TextView snip;
            TextView star;
        }

        public View getView(int pos, View convert, ViewGroup parent) {
            final MailClient.MsgSummary ms = messages.get(pos);
            RowHolder h;
            LinearLayout row;
            if (convert instanceof LinearLayout && convert.getTag() instanceof RowHolder) {
                row = (LinearLayout) convert;
                h = (RowHolder) row.getTag();
            } else {
                row = new LinearLayout(MainActivity.this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setPadding(Ui.dp(MainActivity.this, 14), Ui.dp(MainActivity.this, 12),
                        Ui.dp(MainActivity.this, 10), Ui.dp(MainActivity.this, 12));
                row.setGravity(Gravity.TOP);
                h = new RowHolder();
                h.row = row;
                h.avatar = Ui.avatar(MainActivity.this, ms.from);
                row.addView(h.avatar);
                LinearLayout mid = new LinearLayout(MainActivity.this);
                mid.setOrientation(LinearLayout.VERTICAL);
                LinearLayout.LayoutParams midP = new LinearLayout.LayoutParams(0, -2, 1f);
                midP.leftMargin = Ui.dp(MainActivity.this, 12);
                row.addView(mid, midP);
                LinearLayout top = new LinearLayout(MainActivity.this);
                top.setOrientation(LinearLayout.HORIZONTAL);
                h.from = Ui.label(MainActivity.this, "", 15, Ui.TEXT, false);
                top.addView(h.from, new LinearLayout.LayoutParams(0, -2, 1f));
                h.date = Ui.label(MainActivity.this, "", 12, Ui.MUTED, false);
                top.addView(h.date);
                mid.addView(top);
                h.subj = Ui.label(MainActivity.this, "", 15, Ui.TEXT, false);
                h.subj.setSingleLine(true);
                h.subj.setEllipsize(android.text.TextUtils.TruncateAt.END);
                LinearLayout.LayoutParams sP = new LinearLayout.LayoutParams(-1, -2);
                sP.topMargin = Ui.dp(MainActivity.this, 2);
                mid.addView(h.subj, sP);
                h.snip = Ui.label(MainActivity.this, "", 13, Ui.MUTED, false);
                h.snip.setSingleLine(true);
                h.snip.setEllipsize(android.text.TextUtils.TruncateAt.END);
                mid.addView(h.snip);
                h.star = Ui.label(MainActivity.this, "☆", 22, Color.rgb(190, 190, 190), false);
                h.star.setPadding(Ui.dp(MainActivity.this, 8), 0, Ui.dp(MainActivity.this, 2), 0);
                h.star.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        MailClient.MsgSummary m = (MailClient.MsgSummary) v.getTag();
                        if (m != null) toggleStar(m);
                    }
                });
                row.addView(h.star);
                row.setTag(h);
            }
            boolean isSel = selected.contains(ms.uid);
            row.setBackgroundColor(isSel ? Color.rgb(238, 238, 238) : Ui.CARD);
            Ui.bindAvatar(h.avatar, ms.from);
            h.from.setText((ms.seen ? "" : "● ") + displayFrom(ms.from));
            h.from.setTextColor(ms.seen ? Ui.TEXT : Ui.ACCENT_DARK);
            h.from.setTypeface(null, ms.seen ? android.graphics.Typeface.NORMAL : android.graphics.Typeface.BOLD);
            h.date.setText(fmtDate(ms.date));
            h.subj.setText((ms.hasAttach ? "📎 " : "") + ms.subject);
            h.subj.setTypeface(null, ms.seen ? android.graphics.Typeface.NORMAL : android.graphics.Typeface.BOLD);
            if (ms.snippet != null && ms.snippet.length() > 0) {
                h.snip.setVisibility(View.VISIBLE);
                h.snip.setText(ms.snippet);
            } else {
                h.snip.setVisibility(View.GONE);
            }
            h.star.setText(ms.starred ? "★" : "☆");
            h.star.setTextColor(ms.starred ? Color.rgb(17, 17, 17) : Color.rgb(190, 190, 190));
            h.star.setTag(ms);
            return row;
        }

        private String displayFrom(String from) {
            if (from == null) return "";
            int lt = from.indexOf('<');
            if (lt > 0) {
                String name = from.substring(0, lt).trim().replace("\"", "");
                if (name.length() > 0) return name;
            }
            return from;
        }
    }
}
