package com.voicemic.a166p;

import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.widget.*;

final class Ui {
    static int dp(android.content.Context c, int v) {
        return (int) (v * c.getResources().getDisplayMetrics().density);
    }

    static GradientDrawable box(android.content.Context c, int radius, int... colors) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                colors.length == 1 ? new int[]{colors[0], colors[0]} : colors);
        g.setCornerRadius(dp(c, radius));
        return g;
    }

    static void paint(android.view.View v, GradientDrawable g) {
        v.setBackground(new RippleDrawable(ColorStateList.valueOf(0x55FFFFFF), g, null));
    }

    /** Colour a button by what it does, and give it breathing room inside its parent. */
    static void style(Button b) {
        android.content.Context c = b.getContext();
        String t = b.getText().toString();
        int[] col;
        if (t.startsWith("\u25B6")) col = new int[]{0xFF1E2247, 0xFF2A2F5E};
        else if (t.contains("পাঠাও") || t.contains("সেন্ড")) col = new int[]{0xFF7C3AED, 0xFFEC4899};
        else if (t.contains("বন্ধ") || t.contains("থামাও")) col = new int[]{0xFFE11D48, 0xFFF97316};
        else if (t.contains("চালু")) col = new int[]{0xFF059669, 0xFF06B6D4};
        else col = new int[]{0xFF4338CA, 0xFF2563EB};
        paint(b, box(c, 16, col));
        b.setTextColor(-1);
        b.setStateListAnimator(null);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.setMargins(0, dp(c, 5), 0, dp(c, 5));
        b.setLayoutParams(p);
    }

    static void input(EditText e) {
        android.content.Context c = e.getContext();
        GradientDrawable g = box(c, 14, 0xFF171A35);
        g.setStroke(dp(c, 1), 0xFF4C51A0);
        e.setBackground(g);
        e.setTextColor(-1);
        e.setHintTextColor(0xFF8E93C2);
        e.setPadding(dp(c, 14), dp(c, 12), dp(c, 14), dp(c, 12));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.setMargins(0, dp(c, 5), 0, dp(c, 5));
        e.setLayoutParams(p);
    }
}
