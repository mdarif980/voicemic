package com.voicemic.a166p;

import android.content.Context;
import android.media.*;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;
import org.json.JSONObject;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

final class Core {
    static final int RATE = 48000;
    static final ExecutorService io = Executors.newSingleThreadExecutor();   // network, decode
    static final ExecutorService pipe = Executors.newSingleThreadExecutor(); // to injector
    static final Handler ui = new Handler(Looper.getMainLooper());
    static volatile boolean injecting;
    static volatile String playing = "";   // card file name now being played
    static volatile long playUntil;
    static volatile Runnable onChange;
    private static java.lang.Process proc;
    private static DataOutputStream out;
    private static AudioTrack speaker;
    static final StringBuilder log = new StringBuilder();

    static void say(Context c, String msg) {
        Context app = c.getApplicationContext();
        ui.post(() -> Toast.makeText(app, msg, Toast.LENGTH_LONG).show());
    }

    private static void addLog(String line) {
        synchronized (log) { log.append(line).append('\n'); }
        if (onChange != null) ui.post(() -> { if (onChange != null) onChange.run(); });
    }

    static synchronized void startInjection(Context c) {
        if (proc != null) return;
        synchronized (log) { log.setLength(0); }
        try {
            String cmd = "CLASSPATH='" + c.getPackageCodePath() + "' exec app_process /system/bin "
                    + Injector.class.getName();
            java.lang.Process p = new ProcessBuilder("su", "2000", "-c", cmd).redirectErrorStream(true).start();
            proc = p;
            out = new DataOutputStream(new BufferedOutputStream(p.getOutputStream()));
            new Thread(() -> {
                try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
                    String line;
                    while ((line = r.readLine()) != null) {
                        if (line.equals("READY")) injecting = true;
                        addLog(line);
                    }
                } catch (IOException ignored) {
                }
                ended(p);
            }).start();
        } catch (IOException e) {
            addLog("su পাওয়া যায়নি। KernelSU-তে এই অ্যাপকে root দিন। " + e.getMessage());
        }
    }

    private static synchronized void ended(java.lang.Process p) {
        if (proc != p) return;
        proc = null;
        injecting = false;
        playUntil = 0;
        addLog("ইনজেকশন বন্ধ");
    }

    static synchronized void stopInjection() {
        if (proc == null) return;
        try { out.close(); } catch (IOException ignored) { }
        java.lang.Process p = proc;
        ui.postDelayed(p::destroy, 1500);
        playUntil = 0;
        injecting = false;
    }

    /** Plays into the game mic when injection is on, otherwise on the speaker. */
    static void play(Context c, byte[] pcm) {
        play(c, pcm, "");
    }

    static void play(Context c, byte[] pcm, String card) {
        playing = card;
        playUntil = android.os.SystemClock.uptimeMillis() + pcm.length * 1000L / (RATE * 2);
        DataOutputStream o = out;
        if (injecting && o != null) {
            preview(c, pcm);
            pipe.execute(() -> {
                try { o.writeInt(-1); o.writeInt(pcm.length); o.write(pcm); o.flush(); }
                catch (IOException e) { say(c, "মাইকে পাঠানো যায়নি"); }
            });
        } else {
            preview(c, pcm);
        }
    }

    static synchronized void preview(Context c, byte[] pcm) {
        stopSpeaker();
        if (pcm.length == 0) return;
        speaker = new AudioTrack.Builder()
                .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build())
                .setAudioFormat(new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(pcm.length).build();
        speaker.write(pcm, 0, pcm.length);
        speaker.play();
    }

    private static synchronized void stopSpeaker() {
        if (speaker != null) { speaker.release(); speaker = null; }
    }

    static void stopSound() {
        playUntil = 0;
        stopSpeaker();
        DataOutputStream o = out;
        if (injecting && o != null) pipe.execute(() -> {
            try { o.writeInt(-1); o.flush(); } catch (IOException ignored) { }
        });
    }

    // ---- sound cards ----
    static File dir(Context c) {
        File d = new File(c.getFilesDir(), "cards");
        d.mkdirs();
        return d;
    }

    static File[] cards(Context c) {
        File[] f = dir(c).listFiles();
        if (f == null) return new File[0];
        java.util.Arrays.sort(f);
        return f;
    }

    static String title(File f) { return f.getName().replaceAll("\\.pcm$", ""); }

    static File image(Context c, File card) {
        File d = new File(c.getFilesDir(), "img");
        d.mkdirs();
        return new File(d, title(card) + ".png");
    }

    static String clean(String name) {
        String n = name.replaceAll("[\\\\/:*?\"<>|\\n]", " ").trim();
        if (n.length() > 30) n = n.substring(0, 30);
        return n.isEmpty() ? "sound" : n;
    }

    static void rename(Context c, File card, String name) {
        String n = clean(name);
        if (n.equals(title(card))) return;
        File to = new File(dir(c), n + ".pcm");
        for (int i = 2; to.exists(); i++) to = new File(dir(c), n + " " + i + ".pcm");
        File oldImg = image(c, card), newImg = image(c, to);
        if (card.renameTo(to)) {
            newImg.delete();
            oldImg.renameTo(newImg);
        }
    }

    static void delete(Context c, File card) {
        image(c, card).delete();
        card.delete();
    }

    static File save(Context c, String name, byte[] pcm) throws IOException {
        String n = clean(name);
        File f = new File(dir(c), n + ".pcm");
        for (int i = 2; f.exists(); i++) f = new File(dir(c), n + " " + i + ".pcm");
        try (FileOutputStream o = new FileOutputStream(f)) { o.write(pcm); }
        image(c, f).delete();
        return f;
    }

    static byte[] read(File f) throws IOException {
        try (FileInputStream in = new FileInputStream(f)) { return in.readAllBytes(); }
    }

    static void playCard(Context c, File f) {
        io.execute(() -> {
            try { play(c, read(f), f.getName()); } catch (IOException e) { say(c, "ফাইল পড়া যায়নি"); }
        });
    }

    // ---- Cartesia text to speech (user's own key) ----
    static void speak(Context c, String text, Runnable done) {
        android.content.SharedPreferences p = c.getSharedPreferences("s", 0);
        String key = p.getString("key", ""), voice = p.getString("voice", "");
        if (key.isEmpty() || voice.isEmpty() || text.trim().isEmpty()) {
            say(c, "API key, Voice ID আর লেখা তিনটাই দিন");
            return;
        }
        io.execute(() -> {
            try {
                JSONObject body = new JSONObject()
                        .put("model_id", "sonic-3.6")
                        .put("transcript", text)
                        .put("language", text.matches("(?s).*[\\u0980-\\u09FF].*") ? "bn" : "en")
                        .put("voice", new JSONObject().put("mode", "id").put("id", voice))
                        .put("output_format", new JSONObject().put("container", "raw")
                                .put("encoding", "pcm_s16le").put("sample_rate", RATE));
                HttpURLConnection h = (HttpURLConnection) new URL("https://api.cartesia.ai/tts/bytes").openConnection();
                h.setConnectTimeout(15000);
                h.setReadTimeout(30000);
                h.setRequestMethod("POST");
                h.setDoOutput(true);
                h.setRequestProperty("Authorization", "Bearer " + key);
                h.setRequestProperty("Cartesia-Version", "2026-08-14");
                h.setRequestProperty("Content-Type", "application/json");
                try (OutputStream o = h.getOutputStream()) { o.write(body.toString().getBytes(StandardCharsets.UTF_8)); }
                int code = h.getResponseCode();
                if (code != 200) {
                    InputStream es = h.getErrorStream();
                    String err = es == null ? "" : new String(es.readAllBytes(), StandardCharsets.UTF_8);
                    say(c, "Cartesia error " + code + ": " + err);
                    return;
                }
                byte[] pcm;
                try (InputStream in = h.getInputStream()) { pcm = in.readAllBytes(); }
                play(c, pcm);
                c.getSharedPreferences("s", 0).edit().putString("last", text).apply();
                try (FileOutputStream o = new FileOutputStream(new File(c.getCacheDir(), "last.pcm"))) { o.write(pcm); }
                if (done != null) ui.post(done);
            } catch (Exception e) {
                say(c, "ভয়েস বানানো যায়নি: " + e.getMessage());
            }
        });
    }

    // ---- audio/video file -> 48k mono PCM16 (first 2 minutes) ----
    static byte[] decode(Context c, Uri uri) throws Exception {
        MediaExtractor ex = new MediaExtractor();
        MediaCodec codec = null;
        try {
            ex.setDataSource(c, uri, null);
            MediaFormat format = null;
            for (int i = 0; i < ex.getTrackCount(); i++) {
                MediaFormat f = ex.getTrackFormat(i);
                if (f.getString(MediaFormat.KEY_MIME).startsWith("audio/")) { ex.selectTrack(i); format = f; break; }
            }
            if (format == null) throw new IOException("অডিও নেই");
            codec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME));
            codec.configure(format, null, null, 0);
            codec.start();
            int rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE);
            int ch = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
            boolean isFloat = false, inputDone = false;
            ByteArrayOutputStream raw = new ByteArrayOutputStream(); // mono at source rate
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            long lastProgress = System.currentTimeMillis();
            while (raw.size() < rate * 2 * 120) {
                if (!inputDone) {
                    int in = codec.dequeueInputBuffer(10000);
                    if (in >= 0) {
                        int n = ex.readSampleData(codec.getInputBuffer(in), 0);
                        if (n < 0) {
                            codec.queueInputBuffer(in, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inputDone = true;
                        } else {
                            codec.queueInputBuffer(in, 0, n, ex.getSampleTime(), 0);
                            ex.advance();
                        }
                    }
                }
                int o = codec.dequeueOutputBuffer(info, 10000);
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    MediaFormat f = codec.getOutputFormat();
                    rate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                    ch = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                    isFloat = f.containsKey(MediaFormat.KEY_PCM_ENCODING)
                            && f.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT;
                } else if (o >= 0) {
                    lastProgress = System.currentTimeMillis();
                    ByteBuffer b = codec.getOutputBuffer(o);
                    b.position(info.offset);
                    b.limit(info.offset + info.size);
                    b.order(ByteOrder.nativeOrder());
                    int size = isFloat ? 4 : 2;
                    while (b.remaining() >= size * ch) {
                        int sum = 0;
                        for (int k = 0; k < ch; k++)
                            sum += isFloat ? (int) (Math.max(-1f, Math.min(1f, b.getFloat())) * 32767) : b.getShort();
                        int s = sum / ch;
                        raw.write(s);
                        raw.write(s >> 8);
                    }
                    codec.releaseOutputBuffer(o, false);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break;
                } else if (System.currentTimeMillis() - lastProgress > 5000) {
                    break;
                }
            }
            return resample(raw.toByteArray(), rate);
        } finally {
            if (codec != null) codec.release();
            ex.release();
        }
    }

    static byte[] resample(byte[] src, int rate) {
        if (rate == RATE || src.length < 4) return src;
        ByteBuffer in = ByteBuffer.wrap(src).order(ByteOrder.LITTLE_ENDIAN);
        int n = src.length / 2, m = (int) ((long) n * RATE / rate);
        ByteBuffer out = ByteBuffer.allocate(m * 2).order(ByteOrder.LITTLE_ENDIAN);
        for (int i = 0; i < m; i++) {
            double pos = (double) i * rate / RATE;
            int a = Math.min((int) pos, n - 1), b = Math.min(a + 1, n - 1);
            double t = pos - a;
            out.putShort((short) (in.getShort(a * 2) * (1 - t) + in.getShort(b * 2) * t));
        }
        return out.array();
    }
}
