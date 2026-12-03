package io.github.memoriturus.morimail;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

import javax.activation.DataHandler;
import javax.mail.Part;
import javax.mail.Session;
import javax.mail.internet.MimeBodyPart;
import javax.mail.internet.MimeMessage;
import javax.mail.internet.MimeMultipart;
import javax.mail.util.ByteArrayDataSource;

/** 桌面测试：附件序号只数附件；收集和查找必须对齐（含嵌套和转发邮件）。 */
public class TestAttachments {
    static void check(boolean cond, String name) {
        if (!cond) throw new RuntimeException("失败：" + name);
        System.out.println("通过 " + name);
    }

    static MimeBodyPart attach(String name, String body) throws Exception {
        MimeBodyPart p = new MimeBodyPart();
        p.setDataHandler(new DataHandler(new ByteArrayDataSource(body.getBytes("UTF-8"), "text/plain")));
        p.setFileName(name);
        p.setDisposition(Part.ATTACHMENT);
        return p;
    }

    static String readPart(Part p) throws Exception {
        InputStream in = p.getInputStream();
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
        in.close();
        return new String(bos.toByteArray(), "UTF-8");
    }

    public static void main(String[] args) throws Exception {
        Session s = Session.getInstance(new Properties());

        MimeBodyPart plain = new MimeBodyPart();
        plain.setText("Body", "UTF-8");
        MimeBodyPart html = new MimeBodyPart();
        html.setContent("<p>Body</p>", "text/html; charset=UTF-8");
        MimeMultipart alt = new MimeMultipart("alternative");
        alt.addBodyPart(plain);
        alt.addBodyPart(html);
        MimeBodyPart altPart = new MimeBodyPart();
        altPart.setContent(alt);

        MimeMultipart inner = new MimeMultipart("mixed");
        inner.addBodyPart(attach("b.bin", "BBB-content"));
        MimeBodyPart img = new MimeBodyPart();
        img.setDataHandler(new DataHandler(new ByteArrayDataSource(new byte[]{1, 2, 3}, "image/png")));
        img.setFileName("img.png");
        img.setDisposition(Part.INLINE);
        inner.addBodyPart(img);
        MimeBodyPart innerPart = new MimeBodyPart();
        innerPart.setContent(inner);

        MimeMessage fwdMsg = new MimeMessage(s);
        fwdMsg.setSubject("forwarded");
        MimeMultipart fwdMp = new MimeMultipart("mixed");
        MimeBodyPart fwdText = new MimeBodyPart();
        fwdText.setText("Forwarded body", "UTF-8");
        fwdMp.addBodyPart(fwdText);
        fwdMp.addBodyPart(attach("inner.txt", "INNER-content"));
        fwdMsg.setContent(fwdMp);
        fwdMsg.saveChanges();
        MimeBodyPart fwd = new MimeBodyPart();
        fwd.setContent(fwdMsg, "message/rfc822");

        MimeMultipart root = new MimeMultipart("mixed");
        root.addBodyPart(altPart);
        root.addBodyPart(attach("a.txt", "AAA-content"));
        root.addBodyPart(innerPart);
        root.addBodyPart(fwd);

        MimeMessage msg = new MimeMessage(s);
        msg.setSubject("attach-test");
        msg.setContent(root);
        msg.saveChanges();

        List<MailClient.AttachmentInfo> out = new ArrayList<MailClient.AttachmentInfo>();
        MailClient.collectAttachments(msg, out, new int[]{0});
        check(out.size() == 4, "count-4-got-" + out.size());
        check(out.get(0).index == 0 && "a.txt".equals(out.get(0).name), "idx0-a");
        check(out.get(1).index == 1 && "b.bin".equals(out.get(1).name), "idx1-b");
        check(out.get(2).index == 2 && "img.png".equals(out.get(2).name), "idx2-img");
        check(out.get(3).index == 3, "idx3-rfc822");

        Part p0 = MailClient.findPart(msg, 0, new int[]{0});
        check(p0 != null && readPart(p0).contains("AAA-content"), "find0-content");
        Part p1 = MailClient.findPart(msg, 1, new int[]{0});
        check(p1 != null && readPart(p1).contains("BBB-content"), "find1-content");
        Part p3 = MailClient.findPart(msg, 3, new int[]{0});
        check(p3 != null && p3.isMimeType("message/rfc822"), "find3-rfc822");
        check(MailClient.findPart(msg, 4, new int[]{0}) == null, "find4-null");
        System.out.println("附件测试全部通过");
    }
}
