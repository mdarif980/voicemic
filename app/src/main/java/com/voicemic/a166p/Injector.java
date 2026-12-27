package com.voicemic.a166p;

import android.annotation.SuppressLint;
import android.content.AttributionSource;
import android.content.Context;
import android.content.ContextWrapper;
import android.media.*;
import android.os.Looper;
import android.os.Process;
import java.io.*;
import java.lang.reflect.*;
import java.util.concurrent.LinkedBlockingQueue;

/** Runs under app_process as uid 2000 (shell). PCM frames (48k mono 16-bit) arrive on stdin. */
@SuppressLint({"PrivateApi", "WrongConstant", "DiscouragedPrivateApi"})
public final class Injector {
    static final int RATE = 48000, CHUNK = 1920; // 20 ms
    static final LinkedBlockingQueue<byte[]> queue = new LinkedBlockingQueue<>();
    static volatile boolean alive = true;

    public static void main(String[] args) {
        try {
            run();
        } catch (Throwable t) {
            while (t instanceof InvocationTargetException && t.getCause() != null) t = t.getCause();
            System.out.println("ERROR " + t);
            t.printStackTrace(System.out);
        }
        System.exit(0);
    }

    static Context shellContext() throws Exception {
        Looper.prepareMainLooper();
        Class<?> at = Class.forName("android.app.ActivityThread");
        Constructor<?> c = at.getDeclaredConstructor();
        c.setAccessible(true);
        Object thread = c.newInstance();
        Field current = at.getDeclaredField("sCurrentActivityThread");
        current.setAccessible(true);
        current.set(null, thread);
        Field system = at.getDeclaredField("mSystemThread");
        system.setAccessible(true);
        system.setBoolean(thread, true);
        Constructor<?> k = Class.forName("android.app.ConfigurationController").getDeclaredConstructor(Class.forName("android.app.ActivityThreadInternal")); k.setAccessible(true); Field f = at.getDeclaredField("mConfigurationController"); f.setAccessible(true); f.set(thread, k.newInstance(thread));
        Context base = (Context) at.getDeclaredMethod("getSystemContext").invoke(thread);
        return new ContextWrapper(base) {
            @Override public String getPackageName() { return "com.android.shell"; }
            @Override public String getOpPackageName() { return "com.android.shell"; }
            @Override public AttributionSource getAttributionSource() {
                return new AttributionSource.Builder(Process.SHELL_UID).setPackageName("com.android.shell").build();
            }
            @Override public Context getApplicationContext() { return this; }
        };
    }

    static void run() throws Exception {
        Context ctx = shellContext();

        Class<?> ruleC = Class.forName("android.media.audiopolicy.AudioMixingRule");
        Class<?> ruleB = Class.forName("android.media.audiopolicy.AudioMixingRule$Builder");
        Class<?> mixC = Class.forName("android.media.audiopolicy.AudioMix");
        Class<?> mixB = Class.forName("android.media.audiopolicy.AudioMix$Builder");
        Class<?> polC = Class.forName("android.media.audiopolicy.AudioPolicy");
        Class<?> polB = Class.forName("android.media.audiopolicy.AudioPolicy$Builder");

        // Match every capture source a game may use for voice chat.
        Object rb = ruleB.getConstructor().newInstance();
        Method addRule = ruleB.getMethod("addMixRule", int.class, Object.class);
        int[] sources = {0 /*DEFAULT*/, 1 /*MIC*/, 6 /*VOICE_RECOGNITION*/, 7 /*VOICE_COMMUNICATION*/};
        for (int s : sources) {
            AudioAttributes.Builder ab = new AudioAttributes.Builder();
            AudioAttributes.Builder.class.getMethod("setCapturePreset", int.class).invoke(ab, s);
            addRule.invoke(rb, 0x2 /*RULE_MATCH_ATTRIBUTE_CAPTURE_PRESET*/, ab.build());
        }
        Object rule = ruleB.getMethod("build").invoke(rb);

        AudioFormat fmt = new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build();
        Object mb = mixB.getConstructor(ruleC).newInstance(rule);
        mixB.getMethod("setFormat", AudioFormat.class).invoke(mb, fmt);
        mixB.getMethod("setRouteFlags", int.class).invoke(mb, 0x2 /*LOOP_BACK*/);
        Object mix = mixB.getMethod("build").invoke(mb);

        Object pb = polB.getConstructor(Context.class).newInstance(ctx);
        polB.getMethod("addMix", mixC).invoke(pb, mix);
        Object policy = polB.getMethod("build").invoke(pb);

        Method reg = AudioManager.class.getDeclaredMethod("registerAudioPolicyStatic", polC);
        reg.setAccessible(true);
        int r = (Integer) reg.invoke(null, policy);
        if (r != 0) { System.out.println("ERROR registerAudioPolicy = " + r); return; }

        AudioTrack track = (AudioTrack) polC.getMethod("createAudioTrackSource", mixC).invoke(policy, mix);
        if (track == null) { System.out.println("ERROR AudioTrack source = null"); return; }
        track.play();

        Thread reader = new Thread(() -> {
            try (DataInputStream in = new DataInputStream(System.in)) {
                while (true) {
                    int n = in.readInt();
                    if (n < 0) { queue.clear(); continue; }
                    byte[] data = new byte[n];
                    in.readFully(data);
                    for (int off = 0; off < n; off += CHUNK) {
                        byte[] part = new byte[CHUNK];
                        System.arraycopy(data, off, part, 0, Math.min(CHUNK, n - off));
                        queue.add(part);
                    }
                }
            } catch (IOException ignored) {
            }
            alive = false;
        });
        reader.start();
        System.out.println("READY");

        byte[] silence = new byte[CHUNK];
        while (alive) {
            byte[] b = queue.poll();
            int w = track.write(b != null ? b : silence, 0, CHUNK);
            if (w < 0) { System.out.println("ERROR write = " + w); break; }
        }
        track.stop();
        track.release();
    }
}
