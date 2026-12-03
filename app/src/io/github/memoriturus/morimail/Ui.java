package io.github.memoriturus.morimail;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;

public class Ui {
    public static final int BG = Color.rgb(250, 250, 250);
    public static final int CARD = Color.WHITE;
    public static final int ACCENT = Color.rgb(17, 17, 17);
    public static final int ACCENT_DARK = Color.rgb(17, 17, 17);
    public static final int TEXT = Color.rgb(17, 17, 17);
    public static final int MUTED = Color.rgb(115, 115, 115);

    public static int dp(Context c, int v) {
        return (int) (v * c.getResources().getDisplayMetrics().density + 0.5f);
    }

    public static Button accentButton(Context c, String text) {
        Button b = new Button(c);
        b.setText(text);
        b.setTextColor(Color.WHITE);
        b.setTextSize(16);
        GradientDrawable g = new GradientDrawable();
        g.setColor(ACCENT);
        g.setCornerRadius(dp(c, 8));
        b.setBackground(g);
        b.setPadding(dp(c, 16), dp(c, 10), dp(c, 16), dp(c, 10));
        return b;
    }

    public static Button softButton(Context c, String text) {
        Button b = new Button(c);
        b.setText(text);
        b.setTextColor(ACCENT_DARK);
        b.setTextSize(15);
        GradientDrawable g = new GradientDrawable();
        g.setColor(Color.rgb(238, 238, 238));
        g.setCornerRadius(dp(c, 8));
        g.setStroke(dp(c, 1), Color.rgb(204, 204, 204));
        b.setBackground(g);
        b.setPadding(dp(c, 14), dp(c, 8), dp(c, 14), dp(c, 8));
        return b;
    }

    public static TextView label(Context c, String text, float sp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(text);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        return t;
    }

    private static final int[] AVATAR_COLORS = {
            Color.rgb(17, 17, 17), Color.rgb(51, 51, 51), Color.rgb(85, 85, 85),
            Color.rgb(34, 34, 34), Color.rgb(68, 68, 68), Color.rgb(102, 102, 102),
            Color.rgb(26, 26, 26), Color.rgb(76, 76, 76)
    };

    public static TextView avatar(Context c, String from) {
        String initial = "?";
        if (from != null && from.trim().length() > 0) {
            String t = from.trim();
            // 有名字就取名字首字，否则取邮箱首字母
            initial = t.substring(0, 1).toUpperCase();
        }
        int idx = Math.floorMod(from == null ? 0 : from.hashCode(), AVATAR_COLORS.length);
        TextView t = new TextView(c);
        t.setText(initial);
        t.setTextColor(Color.WHITE);
        t.setTextSize(18);
        t.setGravity(android.view.Gravity.CENTER);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(AVATAR_COLORS[idx]);
        t.setBackground(g);
        int s = dp(c, 44);
        t.setLayoutParams(new android.widget.LinearLayout.LayoutParams(s, s));
        return t;
    }

    /** 复用列表行时只刷新头像文字与底色，不用重造整个头像 View。 */
    public static void bindAvatar(TextView t, String from) {
        String initial = "?";
        if (from != null && from.trim().length() > 0) {
            initial = from.trim().substring(0, 1).toUpperCase();
        }
        t.setText(initial);
        int idx = Math.floorMod(from == null ? 0 : from.hashCode(), AVATAR_COLORS.length);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(AVATAR_COLORS[idx]);
        t.setBackground(g);
    }

    public static Button fab(Context c, String text) {
        Button b = new Button(c);
        b.setText(text);
        b.setTextColor(Color.WHITE);
        b.setTextSize(22);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(ACCENT);
        b.setBackground(g);
        b.setElevation(dp(c, 2));
        return b;
    }

    public static View divider(Context c) {
        View v = new View(c);
        v.setBackgroundColor(Color.rgb(229, 229, 229));
        return v;
    }
}
