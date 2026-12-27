package com.voicemic.a166p;

import android.app.*;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.PixelFormat;
import android.os.IBinder;
import android.view.*;
import android.widget.*;
import java.io.File;

public class OverlayService extends Service {
    private WindowManager wm;
    private LinearLayout box, panel;
    private WindowManager.LayoutParams lp;

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public void onCreate() {
        super.onCreate();
        getSystemService(NotificationManager.class).createNotificationChannel(
                new NotificationChannel("o", "Overlay", NotificationManager.IMPORTANCE_LOW));
        startForeground(1, new Notification.Builder(this, "o").setContentTitle("VoiceMic চালু")
                .setSmallIcon(android.R.drawable.ic_btn_speak_now).build(),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
        wm = getSystemService(WindowManager.class);
        lp = new WindowManager.LayoutParams(-2, -2, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.y = 200;
        box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        Button head = new Button(this);
        head.setText("🎙");
        box.addView(head, new LinearLayout.LayoutParams(150, -2));
        Ui.paint(head, Ui.box(this, 40, 0xFF7C3AED, 0xFFEC4899));
        head.setOnTouchListener(new View.OnTouchListener() {
            float x, y;
            int sx, sy;
            boolean moved;
            public boolean onTouch(View v, MotionEvent e) {
                if (e.getAction() == MotionEvent.ACTION_DOWN) {
                    x = e.getRawX(); y = e.getRawY(); sx = lp.x; sy = lp.y; moved = false;
                } else if (e.getAction() == MotionEvent.ACTION_MOVE) {
                    if (Math.abs(e.getRawX() - x) + Math.abs(e.getRawY() - y) > 20) moved = true;
                    if (moved) {
                        lp.x = sx + (int) (e.getRawX() - x);
                        lp.y = sy + (int) (e.getRawY() - y);
                        wm.updateViewLayout(box, lp);
                    }
                } else if (e.getAction() == MotionEvent.ACTION_UP && !moved) {
                    toggle();
                }
                return true;
            }
        });
        wm.addView(box, lp);
    }

    private void toggle() {
        if (panel != null) {
            box.removeView(panel);
            panel = null;
            lp.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
            wm.updateViewLayout(box, lp);
            return;
        }
        panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackground(Ui.box(this, 18, 0xF20B0D1F, 0xF21B1038));
        panel.setPadding(16, 16, 16, 16);
        EditText text = new EditText(this);
        text.setHint("লিখে সেন্ড...");
        text.setTextColor(-1);
        text.setHintTextColor(0xFFAAAAAA);
        panel.addView(text);
        Ui.input(text);
        injectionButton(panel);
        button(panel, "➤ সেন্ড", () -> Core.speak(this, text.getText().toString(), null));
        button(panel, "⏹ থামাও", Core::stopSound);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        for (File f : Core.cards(this)) {
            CardView v = new CardView(this, f);
            v.setOnClickListener(x -> Core.playCard(this, f));
            list.addView(v);
        }
        ScrollView sv = new ScrollView(this);
        sv.addView(list);
        panel.addView(sv, new LinearLayout.LayoutParams(-1, 450));
        box.addView(panel, new LinearLayout.LayoutParams(600, -2));
        lp.flags = WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL;
        wm.updateViewLayout(box, lp);
    }

    /** One button that switches between voice injection and the real mic. */
    private void injectionButton(LinearLayout parent) {
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setOnClickListener(v -> {
            if (Core.injecting) Core.stopInjection();
            else Core.startInjection(this);
        });
        parent.addView(b);
        Runnable update = new Runnable() {
            @Override public void run() {
                String label = Core.injecting ? "\uD83D\uDD0A ইনজেকশন বন্ধ (আসল মাইক)" : "\uD83C\uDF99 ইনজেকশন চালু";
                if (!label.contentEquals(b.getText())) {
                    b.setText(label);
                    Ui.style(b);
                }
                if (b.isAttachedToWindow()) b.postDelayed(this, 300);
            }
        };
        b.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) { b.post(update); }
            @Override public void onViewDetachedFromWindow(View v) { b.removeCallbacks(update); }
        });
    }

    private void button(LinearLayout parent, String label, Runnable action) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setOnClickListener(v -> action.run());
        parent.addView(b);
        Ui.style(b);
    }

    @Override public void onDestroy() {
        wm.removeView(box);
        super.onDestroy();
    }
}
