package io.github.memoriturus.morimail;

import android.content.Context;
import android.content.SharedPreferences;

/** 服务器设置：地址、端口、后台地址存本地，启动时喂给 MailClient。 */
public class ServerConfig {
    public static final String DEFAULT_HOST = "mail.example.com";
    public static final int DEFAULT_IMAP_PORT = 993;
    public static final int DEFAULT_SMTP_PORT = 587;
    public static final String DEFAULT_ADMIN_URL = "";

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("server", Context.MODE_PRIVATE);
    }

    public static String host(Context c) {
        return prefs(c).getString("host", DEFAULT_HOST);
    }

    public static int imapPort(Context c) {
        return prefs(c).getInt("imap_port", DEFAULT_IMAP_PORT);
    }

    public static int smtpPort(Context c) {
        return prefs(c).getInt("smtp_port", DEFAULT_SMTP_PORT);
    }

    public static String adminUrl(Context c) {
        return prefs(c).getString("admin_url", DEFAULT_ADMIN_URL);
    }

    /** 把存好的设置喂给 MailClient。每个界面打开时叫一次就够。 */
    public static void init(Context c) {
        MailClient.setServer(host(c), imapPort(c), smtpPort(c));
    }

    /** 保存设置。成功返回 null，失败返回一句人话。 */
    public static String save(Context c, String host, int imapPort, int smtpPort, String adminUrl) {
        String h = host == null ? "" : host.trim();
        if (h.length() == 0) return "服务器地址不能为空呀";
        if (h.contains("://") || h.contains("/") || h.contains(" ") || h.contains(":")) {
            return "服务器地址只填域名或 IP，不要带 https:// 和端口";
        }
        if (imapPort < 1 || imapPort > 65535) return "IMAP 端口不对，填 1-65535 的数字";
        if (smtpPort < 1 || smtpPort > 65535) return "SMTP 端口不对，填 1-65535 的数字";
        String a = adminUrl == null ? "" : adminUrl.trim();
        if (a.length() > 0 && !a.startsWith("https://")) {
            return "后台地址要 https 开头，不填也可以";
        }
        prefs(c).edit()
                .putString("host", h)
                .putInt("imap_port", imapPort)
                .putInt("smtp_port", smtpPort)
                .putString("admin_url", a)
                .apply();
        MailClient.setServer(h, imapPort, smtpPort);
        return null;
    }
}
