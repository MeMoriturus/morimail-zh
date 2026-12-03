import io.github.memoriturus.morimail.MailClient;
import java.io.ByteArrayOutputStream;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.List;

public class TestMail {
    public static void main(String[] args) throws Exception {
        String email = args[0];
        String pw = args[1];
        String stamp = String.valueOf(System.currentTimeMillis());
        String subject = "MoriMail E2E " + stamp;

        MailClient.testConnection(email, pw);
        System.out.println("通过 login");

        List<MailClient.FolderInfo> folders = MailClient.listFolders(email, pw);
        StringBuilder sb = new StringBuilder();
        for (MailClient.FolderInfo f : folders) sb.append(f.name).append(" ");
        System.out.println("文件夹： " + sb.toString().trim());
        System.out.println("通过 folders");

        // 给自己发一封带附件的信
        List<MailClient.AttachData> atts = new ArrayList<MailClient.AttachData>();
        MailClient.AttachData a = new MailClient.AttachData();
        a.name = "hello-attachment.txt";
        a.mime = "text/plain";
        a.data = ("attachment-body-" + stamp).getBytes(Charset.forName("UTF-8"));
        atts.add(a);
        MailClient.send(email, pw, email, "", subject, "你好 MoriMail\n端到端测试正文 " + stamp, atts);
        System.out.println("通过 send-with-attachment");

        long uid = -1;
        MailClient.MsgSummary foundMs = null;
        for (int i = 0; i < 12 && uid < 0; i++) {
            Thread.sleep(5000);
            List<MailClient.MsgSummary> list = MailClient.listMessages(email, pw, "INBOX", 10);
            for (MailClient.MsgSummary ms : list) {
                if (subject.equals(ms.subject)) { uid = ms.uid; foundMs = ms; break; }
            }
        }
        if (uid < 0) throw new Exception("测试信没到收件箱");
        System.out.println("通过 receive uid=" + uid);
        if (foundMs.snippet == null || !foundMs.snippet.contains("端到端")) throw new Exception("摘要不对： " + foundMs.snippet);
        System.out.println("通过 snippet");
        if (!foundMs.hasAttach) throw new Exception("附件标记不对");
        System.out.println("通过 hasAttach-flag");

        MailClient.MsgDetail d = MailClient.getMessage(email, pw, "INBOX", uid);
        if (d.body == null || !d.body.contains(stamp)) throw new Exception("正文对不上： " + d.body);
        System.out.println("通过 read body");
        if (d.attachments.size() != 1) throw new Exception("附件数=" + d.attachments.size());
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        MailClient.downloadAttachment(email, pw, "INBOX", uid, d.attachments.get(0).index, bos);
        String got = new String(bos.toByteArray(), Charset.forName("UTF-8"));
        if (!got.contains(stamp)) throw new Exception("附件内容对不上： " + got);
        System.out.println("通过 attachment-download (" + d.attachments.get(0).name + ")");

        // 星标开关
        MailClient.setFlag(email, pw, "INBOX", uid, "star", true);
        MailClient.MsgDetail d2 = MailClient.getMessage(email, pw, "INBOX", uid);
        if (!d2.starred) throw new Exception("星标没设上");
        MailClient.setFlag(email, pw, "INBOX", uid, "star", false);
        System.out.println("通过 star-toggle");

        // 搜索
        List<MailClient.MsgSummary> hits = MailClient.search(email, pw, "INBOX", stamp, 10);
        boolean hitOk = false;
        for (MailClient.MsgSummary ms : hits) if (ms.uid == uid) hitOk = true;
        if (!hitOk) throw new Exception("搜索没找到测试信");
        System.out.println("通过 search");

        // 已发送副本
        List<MailClient.MsgSummary> sent = MailClient.listMessages(email, pw, "Sent", 10);
        boolean inSent = false;
        for (MailClient.MsgSummary ms : sent) if (subject.equals(ms.subject)) inSent = true;
        System.out.println(inSent ? "PASS sent-copy" : "警告 没有已发送副本");

        // 草稿
        MailClient.saveDraft(email, pw, email, "draft-" + stamp, "Draft body");
        List<MailClient.MsgSummary> drafts = MailClient.listMessages(email, pw, "Drafts", 10);
        boolean inDrafts = false;
        long draftUid = -1;
        for (MailClient.MsgSummary ms : drafts) if (("draft-" + stamp).equals(ms.subject)) { inDrafts = true; draftUid = ms.uid; }
        if (!inDrafts) throw new Exception("草稿没存上");
        System.out.println("通过 draft");
        MailClient.deleteMessage(email, pw, "Drafts", draftUid);

        // 收件箱状态（通知用）
        int[] st = MailClient.inboxStatus(email, pw);
        System.out.println("通过 inboxStatus total=" + st[0] + " unread=" + st[1]);
        long latest = MailClient.inboxLatestUid(email, pw);
        if (latest != uid) throw new Exception("latestUid " + latest + " != " + uid);
        System.out.println("通过 latestUid");

        // Delete flow
        MailClient.deleteMessage(email, pw, "INBOX", uid);
        List<MailClient.MsgSummary> trash = MailClient.listMessages(email, pw, "Trash", 10);
        boolean inTrash = false;
        long trashUid = -1;
        for (MailClient.MsgSummary ms : trash) if (subject.equals(ms.subject)) { inTrash = true; trashUid = ms.uid; }
        if (!inTrash) throw new Exception("deleted mail not in Trash");
        System.out.println("通过 delete-to-trash");
        MailClient.deleteMessage(email, pw, "Trash", trashUid);
        System.out.println("通过 permanent-delete");
        System.out.println("端到端测试全部通过");
    }
}
