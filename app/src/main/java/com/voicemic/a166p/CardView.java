package com.voicemic.a166p;

import android.content.Context;
import android.graphics.*;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import java.io.File;

/** One sound card: picture, name, and moving bars while it plays. */
final class CardView extends LinearLayout {
    CardView(Context c, File card) {
        super(c);
        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);
        setPadding(Ui.dp(c, 10), Ui.dp(c, 8), Ui.dp(c, 12), Ui.dp(c, 8));
        Ui.paint(this, Ui.box(c, 16, 0xFF1E2247, 0xFF2A2F5E));
        int size = Ui.dp(c, 44);

        File img = Core.image(c, card);
        Bitmap bm = img.exists() ? BitmapFactory.decodeFile(img.getPath()) : null;
        View pic;
        if (bm != null) {
            ImageView iv = new ImageView(c);
            iv.setImageBitmap(bm);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            pic = iv;
        } else {
            TextView t = new TextView(c);
            t.setText("\uD83C\uDFB5");
            t.setTextSize(20);
            t.setGravity(Gravity.CENTER);
            pic = t;
        }
        pic.setBackground(Ui.box(c, 12, 0xFF7C3AED, 0xFFEC4899));
        pic.setClipToOutline(true);
        addView(pic, new LayoutParams(size, size));

        TextView name = new TextView(c);
        name.setText(Core.title(card));
        name.setTextColor(-1);
        name.setTextSize(15);
        name.setMaxLines(2);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        name.setPadding(Ui.dp(c, 12), 0, Ui.dp(c, 8), 0);
        addView(name, new LayoutParams(0, -2, 1));

        addView(new Bars(c, card.getName()), new LayoutParams(Ui.dp(c, 34), Ui.dp(c, 30)));

        LayoutParams p = new LayoutParams(-1, -2);
        p.setMargins(0, Ui.dp(c, 5), 0, Ui.dp(c, 5));
        setLayoutParams(p);
    }

    private static final class Bars extends View {
        private final String card;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        Bars(Context c, String card) {
            super(c);
            this.card = card;
        }

        @Override protected void onDraw(Canvas canvas) {
            long now = SystemClock.uptimeMillis();
            boolean on = now < Core.playUntil && card.equals(Core.playing);
            float w = getWidth(), h = getHeight(), bar = w / 7;
            if (on) {
                paint.setColor(0xFF34D399);
                for (int i = 0; i < 4; i++) {
                    float level = 0.25f + 0.75f * (float) Math.abs(Math.sin(now / 160.0 + i * 1.3));
                    float x = i * bar * 2;
                    canvas.drawRoundRect(x, h - h * level, x + bar, h, bar / 2, bar / 2, paint);
                }
            } else {
                paint.setColor(0x99FFFFFF);
                Path tri = new Path();
                tri.moveTo(w * 0.3f, h * 0.2f);
                tri.lineTo(w * 0.8f, h * 0.5f);
                tri.lineTo(w * 0.3f, h * 0.8f);
                tri.close();
                canvas.drawPath(tri, paint);
            }
            postInvalidateDelayed(on ? 40 : 200);
        }
    }
}
