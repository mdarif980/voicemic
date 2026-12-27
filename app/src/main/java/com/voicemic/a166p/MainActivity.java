package com.voicemic.a166p;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.widget.*;
import android.graphics.Bitmap;
import android.graphics.ImageDecoder;
import android.media.ThumbnailUtils;
import java.io.File;
import java.io.FileOutputStream;

public class MainActivity extends Activity {
    private LinearLayout cards;
    private TextView status;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 2);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        root.setPadding(pad, pad * 3, pad, pad);

        field(root, "Cartesia API key", "key", true);
        field(root, "Voice ID", "voice", false);
        TextView head = new TextView(this);
        head.setText("\uD83C\uDF99 VoiceMic");
        head.setTextSize(28);
        head.setTextColor(-1);
        head.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        head.setGravity(android.view.Gravity.CENTER);
        head.setPadding(0, pad, 0, pad);
        head.setBackground(Ui.box(this, 22, 0xFF7C3AED, 0xFFEC4899));
        root.addView(head, 0);
        EditText text = new EditText(this);
        text.setHint("এখানে লিখুন...");
        Ui.input(text);
        root.addView(text, new LinearLayout.LayoutParams(-1, -2));
        Ui.input(text);
        button(root, "ভয়েস বানিয়ে পাঠাও", () -> Core.speak(this, text.getText().toString(), null));
        button(root, "শেষ ভয়েস কার্ডে সেভ", this::saveLast);
        button(root, "থামাও", Core::stopSound);
        button(root, "ইনজেকশন চালু (root)", () -> Core.startInjection(this));
        button(root, "ইনজেকশন বন্ধ (আসল মাইক ফেরত)", Core::stopInjection);
        button(root, "ওভারলে চালু", this::overlay);
        button(root, "ওভারলে বন্ধ", () -> stopService(new Intent(this, OverlayService.class)));
        button(root, "অডিও ফাইল যোগ করো", () -> startActivityForResult(
                new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                        .setType("*/*").putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"audio/*", "video/*"}), 1));
        status = new TextView(this);
        status.setTextColor(0xFF7DD3FC);
        status.setPadding(pad, pad / 2, pad, pad / 2);
        status.setBackground(Ui.box(this, 14, 0x33000000));
        status.setTextIsSelectable(true);
        root.addView(status);
        cards = new LinearLayout(this);
        cards.setOrientation(LinearLayout.VERTICAL);
        root.addView(cards);
        ScrollView sv = new ScrollView(this);
        sv.addView(root);
        sv.setFillViewport(true);
        sv.setBackground(Ui.box(this, 0, 0xFF0B0D1F, 0xFF1B1038));
        setContentView(sv);
    }

    @Override protected void onResume() {
        super.onResume();
        Core.onChange = this::showStatus;
        showStatus();
        refresh();
    }

    @Override protected void onPause() {
        Core.onChange = null;
        super.onPause();
    }

    private void showStatus() {
        synchronized (Core.log) {
            status.setText((Core.injecting ? "ইনজেকশন চালু\n" : "ইনজেকশন বন্ধ (স্পিকারে বাজবে)\n") + Core.log);
        }
    }

    private void field(LinearLayout root, String hint, String pref, boolean secret) {
        SharedPreferences p = getSharedPreferences("s", 0);
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setSingleLine();
        if (secret) e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        e.setText(p.getString(pref, ""));
        e.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(Editable s) { p.edit().putString(pref, s.toString().trim()).apply(); }
        });
        Ui.input(e);
        root.addView(e);
        Ui.input(e);
    }

    private void button(LinearLayout root, String label, Runnable action) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setOnClickListener(v -> action.run());
        root.addView(b);
        Ui.style(b);
    }

    private void refresh() {
        cards.removeAllViews();
        for (File f : Core.cards(this)) {
            CardView v = new CardView(this, f);
            v.setOnClickListener(x -> Core.playCard(this, f));
            v.setOnLongClickListener(x -> { menu(f); return true; });
            cards.addView(v);
        }
    }

    private void menu(File f) {
        new AlertDialog.Builder(this).setTitle(Core.title(f))
                .setItems(new String[]{"নাম বদলাও", "গ্যালারি থেকে ছবি দাও", "মুছে ফেলো"}, (d, which) -> {
                    if (which == 0) {
                        askName(f);
                    } else if (which == 1) {
                        getSharedPreferences("s", 0).edit().putString("pick", f.getName()).apply();
                        startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                                .addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"), 3);
                    } else {
                        Core.delete(this, f);
                        refresh();
                    }
                }).show();
    }

    private void askName(File f) {
        EditText e = new EditText(this);
        e.setSingleLine();
        e.setText(Core.title(f));
        e.selectAll();
        new AlertDialog.Builder(this).setTitle("অডিওর নাম").setView(e)
                .setPositiveButton("সেভ", (d, w) -> { Core.rename(this, f, e.getText().toString()); refresh(); })
                .setNegativeButton("থাক", null).show();
    }

    private void setPicture(Uri uri) {
        File card = new File(Core.dir(this), getSharedPreferences("s", 0).getString("pick", ""));
        if (!card.isFile()) return;
        Core.io.execute(() -> {
            try {
                Bitmap full = ImageDecoder.decodeBitmap(ImageDecoder.createSource(getContentResolver(), uri),
                        (decoder, info, src) -> {
                            decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                            int small = Math.min(info.getSize().getWidth(), info.getSize().getHeight());
                            decoder.setTargetSampleSize(Math.max(1, small / 256));
                        });
                try (FileOutputStream o = new FileOutputStream(Core.image(this, card))) {
                    ThumbnailUtils.extractThumbnail(full, 192, 192).compress(Bitmap.CompressFormat.PNG, 100, o);
                }
                Core.ui.post(this::refresh);
            } catch (Exception e) {
                Core.say(this, "ছবি যোগ হয়নি: " + e.getMessage());
            }
        });
    }

    private void saveLast() {
        File last = new File(getCacheDir(), "last.pcm");
        if (!last.exists()) { Core.say(this, "আগে একটা ভয়েস বানান"); return; }
        try {
            Core.save(this, getSharedPreferences("s", 0).getString("last", "voice"), Core.read(last));
            refresh();
        } catch (Exception e) {
            Core.say(this, "সেভ হয়নি");
        }
    }

    private void overlay() {
        if (!Settings.canDrawOverlays(this)) {
            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())));
            return;
        }
        startForegroundService(new Intent(this, OverlayService.class));
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        if (res != RESULT_OK || data == null) return;
        Uri uri = data.getData();
        if (req == 3) { setPicture(uri); return; }
        if (req != 1) return;
        String name = "sound";
        try (Cursor c = getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) name = c.getString(0).replaceAll("\\.[^.]*$", "");
        }
        String title = name;
        Core.io.execute(() -> {
            try {
                File saved = Core.save(this, title, Core.decode(this, uri));
                Core.ui.post(() -> { refresh(); if (!isFinishing()) askName(saved); });
            } catch (Exception e) {
                Core.say(this, "যোগ হয়নি: " + e.getMessage());
            }
        });
    }
}
