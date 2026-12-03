import io.github.memoriturus.morimail.MailClient;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Attribute;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

/** 桌面测试：HTML 清洗器的各种绕过尝试必须全被挡住；正常排版要保留。 */
public class TestSanitizer {
    static void check(boolean cond, String name) {
        if (!cond) throw new RuntimeException("失败：" + name);
        System.out.println("通过 " + name);
    }

    static String clean(String html) {
        return MailClient.sanitizeHtml(html);
    }

    static void blocked(String html, String needle, String name) {
        String out = clean(html);
        check(out == null || !out.toLowerCase().contains(needle.toLowerCase()), name);
    }

    /** 结构断言：重新解析输出后，不得含危险元素、事件属性或危险协议。 */
    static void structurallySafe(String html, String name) {
        String out = clean(html);
        Document d = Jsoup.parse(out == null ? "" : out);
        boolean ok = d.select("script,iframe,form,svg,math,object,embed,base,meta,link,style,input,button").isEmpty();
        for (Element el : d.body().getAllElements()) {
            for (Attribute a : el.attributes()) {
                String k = a.getKey().toLowerCase();
                String v = a.getValue() == null ? "" : a.getValue().trim().toLowerCase();
                if (k.startsWith("on")) ok = false;
                if (v.startsWith("javascript:") || v.startsWith("vbscript:") || v.startsWith("data:text")) ok = false;
            }
        }
        check(ok, name);
    }

    public static void main(String[] args) {
        structurallySafe("<scr<script>ipt>alert(1)</script>", "nested-script");
        blocked("<img src=x onerror=alert(1)>", "onerror", "img-onerror");
        blocked("<table><script>alert(1)</script></table>", "script", "table-script");
        blocked("<svg onload=alert(1)>", "onload", "svg-onload");
        blocked("<svg><script>alert(1)</script></svg>", "alert", "svg-script");
        blocked("<img src=\"data:image/svg+xml;base64,PHN2ZyBvbmxvYWQ9YWxlcnQoMSk+\">", "svg+xml", "svg-data-uri");
        blocked("<iframe srcdoc=\"<script>alert(1)</script>\"></iframe>", "srcdoc", "iframe-srcdoc");
        blocked("<iframe src=\"https://evil.example\"></iframe>", "iframe", "iframe-src");
        blocked("<a href=\"javascript&#58;alert(1)\">x</a>", "javascript", "entity-javascript");
        blocked("<a href=\"&#x6a;avascript:alert(1)\">x</a>", "javascript", "hex-javascript");
        blocked("<a href=\"java&#x09;script:alert(1)\">x</a>", "javascript", "tab-javascript");
        blocked("<a href=\"data:text/html,<script>alert(1)</script>\">x</a>", "data:text/html", "data-html-link");
        blocked("<div style=\"background:url(https://evil.example/t.png)\">x</div>", "url(", "style-url");
        blocked("<div style=\"width:expression(alert(1))\">x</div>", "expression", "style-expression");
        blocked("<div style=\"position:fixed;top:0;left:0;z-index:9999\">x</div>", "position", "style-position");
        blocked("<style>@import url(https://evil.example/a.css);</style><p>x</p>", "@import", "style-import");
        blocked("<form action=\"https://evil.example\"><input type=\"password\"><button>Login</button></form>", "form", "form-blocked");
        blocked("<meta http-equiv=\"refresh\" content=\"0;url=https://evil.example\">", "refresh", "meta-refresh");
        blocked("<base href=\"https://evil.example/\"><a href=\"login\">x</a>", "base", "base-hijack");
        blocked("<body onload=\"evil()\"><p>x</p>", "onload", "body-onload");
        structurallySafe("<math><mtext><table><mglyph><style><!--</style><img title=\"--&gt;&lt;img src=1 onerror=alert(1)&gt;\">", "math-mxss");

        String ok = clean("<table bgcolor=\"#fff\"><tr><td align=\"center\" style=\"color:#333;padding:8px\">"
                + "<font color=\"red\">Hi</font>"
                + "<img src=\"data:image/png;base64,iVBORw0KGgo=\">"
                + "<img src=\"https://example.com/a.png\">"
                + "<a href=\"https://example.com/x\">link</a></td></tr></table>");
        check(ok.contains("bgcolor"), "keep-bgcolor");
        check(ok.contains("color:#333"), "keep-style-color");
        check(ok.contains("padding:8px"), "keep-style-padding");
        check(ok.contains("data:image/png;base64,iVBORw0KGgo="), "keep-data-png");
        check(ok.contains("https://example.com/a.png"), "keep-https-img");
        check(ok.contains("https://example.com/x"), "keep-https-link");
        check(ok.contains("nofollow"), "link-rel-enforced");
        check(ok.contains("Hi"), "keep-text");

        String styled = clean("<p style=\"color:red;background:url(https://evil.example/x)\">y</p>");
        check(styled.contains("color:red") && !styled.contains("url("), "style-partial-keep");

        System.out.println("清洗器测试全部通过");
    }
}
