package com.beykus.gpuprefixproof;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMetadataRetriever;
import android.os.Bundle;
import android.os.Process;
import java.io.File;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

public final class PrefixProof extends Instrumentation {
    private static final String GP = "com.beykus.beygram.data.media.camera.note.gpu.";
    private static final String MEDIA = "com.beykus.beygram.data.media.";
    private static final int SIDE = 480;
    private static final int FRAMES = 60;

    @Override public void onCreate(Bundle arguments) {
        super.onCreate(arguments);
        start();
    }

    @Override public void onStart() {
        Bundle verdict = new Bundle();
        File output = null;
        int status = Activity.RESULT_CANCELED;
        try {
            Context target = getTargetContext();
            check("com.beykus.beygram.dev".equals(target.getPackageName()), "wrong target");
            check(Process.myUid() == target.getApplicationInfo().uid, "wrong app process UID");
            ClassLoader loader = target.getClassLoader();
            Class<?> writer = loader.loadClass(GP + "GpuVideoNoteWriter");
            Class<?> spanInspector = loader.loadClass(GP + "GpuInterruptedTrackInspectionKt");
            Class<?> processor = loader.loadClass(MEDIA + "VideoNoteProcessor");
            check(writer.getClassLoader() == loader && spanInspector.getClassLoader() == loader
                    && processor.getClassLoader() == loader, "wrong production class loader");
            Class<?> funOne = loader.loadClass("kotlin.jvm.functions.Function1");
            Class<?> funZero = loader.loadClass("kotlin.jvm.functions.Function0");
            Class<?> continuation = loader.loadClass("kotlin.coroutines.Continuation");
            Method encode = method(writer, "encodeTestPattern", File.class, long.class, funOne, Integer.class, funZero);
            Method spans = method(spanInspector, "verifyGpuInterruptedTrackSpans", File.class);
            Method inspect = method(processor, "inspectGpuOutput", File.class, continuation);
            Object samples = proxy(funOne, (self, m, args) -> {
                if (!"invoke".equals(m.getName())) return objectMethod(self, m, args);
                int i = (Integer) args[0];
                return (short) (i % 48000 < 4800 ? Math.sin(i * 2.0 * Math.PI * 880 / 48000) * 8000 : 0);
            });
            Object cancelled = proxy(funZero, (self, m, args) -> "invoke".equals(m.getName())
                    ? Boolean.FALSE : objectMethod(self, m, args));
            output = new File(target.getCacheDir(), "synthetic-gpu-prefix-1841.mp4");
            check(!output.exists(), "stale synthetic output file");
            boolean interrupted = (Boolean) call(encode, writer.getField("INSTANCE").get(null), output, 4000L, samples, FRAMES, cancelled);
            check(interrupted, "production writer did not mark interrupted");
            check(output.isFile() && output.length() > 0, "empty output");
            call(spans, null, output);
            Object verified = callSuspend(loader, continuation, inspect, processor.getConstructor(Context.class).newInstance(target), output);
            Class<?> result = verified.getClass();
            long duration = (Long) call(result.getMethod("getDurationMs"), verified);
            check(duration >= 1950L && duration <= 2100L, "duration " + duration);
            check((Boolean) call(result.getMethod("getMaskVerified"), verified), "production mask check failed");
            check((Boolean) call(result.getMethod("getFirstVideoSampleIsSync"), verified), "production sync check failed");
            check((Integer) call(result.getMethod("getDecodedFrameCount"), verified) > 0, "production decode had no frames");
            check("video/avc".equals(call(result.getMethod("getVideoMime"), verified)), "wrong video format");
            check("audio/mp4a-latm".equals(call(result.getMethod("getAudioMime"), verified)), "wrong audio format");
            check((Integer) call(result.getMethod("getWidth"), verified) == SIDE
                    && (Integer) call(result.getMethod("getHeight"), verified) == SIDE, "wrong inspected size");
            Track video = track(output, MediaFormat.MIMETYPE_VIDEO_AVC);
            Track audio = track(output, MediaFormat.MIMETYPE_AUDIO_AAC);
            check(video.samples == FRAMES && audio.samples > 10, "sample counts " + video.samples + "/" + audio.samples);
            check(video.last - video.first >= 1_000_000L, "short visual span");
            check(Math.abs(video.first - audio.first) <= 100_000L
                    && Math.abs(video.last - audio.last) <= 100_000L, "observed A/V skew");
            mask(output, 0, 1_000_000, video.last);
            verdict.putString("proof", "BEYGRAM_GPU_PREFIX_PASS requested_ms=4000 video_frames=60 duration_ms=" + duration
                    + " video_first_us=" + video.first + " video_last_us=" + video.last
                    + " audio_samples=" + audio.samples + " audio_first_us=" + audio.first
                    + " audio_last_us=" + audio.last + " bytes=" + output.length());
            verdict.putString("scope", "production symbols in exact app; synthetic frames/PCM; no camera, mic or Telegram account");
            status = Activity.RESULT_OK;
        } catch (Throwable error) {
            verdict.putString("proof", "BEYGRAM_GPU_PREFIX_FAIL " + error);
            verdict.putString("stack", android.util.Log.getStackTraceString(error));
        } finally {
            if (output != null && output.exists() && !output.delete()) {
                status = Activity.RESULT_CANCELED;
                verdict.putString("proof", "BEYGRAM_GPU_PREFIX_FAIL synthetic cleanup");
            }
            finish(status, verdict);
        }
    }

    private static Object callSuspend(ClassLoader loader, Class<?> continuation, Method inspect, Object owner, File file) throws Throwable {
        Class<?> empty = loader.loadClass("kotlin.coroutines.EmptyCoroutineContext");
        Object context = empty.getField("INSTANCE").get(null);
        Object suspended = loader.loadClass("kotlin.coroutines.intrinsics.CoroutineSingletons")
                .getField("COROUTINE_SUSPENDED").get(null);
        Method throwOnFailure = loader.loadClass("kotlin.ResultKt").getMethod("throwOnFailure", Object.class);
        AtomicReference<Object> resumed = new AtomicReference<>();
        CountDownLatch done = new CountDownLatch(1);
        Object completion = proxy(continuation, (self, m, args) -> {
            if ("getContext".equals(m.getName())) return context;
            if ("resumeWith".equals(m.getName())) {
                resumed.set(args[0]);
                done.countDown();
                return null;
            }
            return objectMethod(self, m, args);
        });
        Object result = call(inspect, owner, file, completion);
        if (result == suspended) {
            check(done.await(45, TimeUnit.SECONDS), "production inspector did not resume");
            result = resumed.get();
        }
        call(throwOnFailure, null, result);
        check(result != null, "production inspector returned null");
        return result;
    }

    private static Method method(Class<?> type, String name, Class<?>... args) {
        Method match = null;
        for (Method m : type.getDeclaredMethods()) {
            boolean mapped = name.equals(m.getName()) || m.getName().startsWith(name + "$");
            if (!mapped || !java.util.Arrays.equals(args, m.getParameterTypes())) continue;
            check(match == null, "ambiguous method " + name);
            match = m;
        }
        check(match != null, "production method missing: " + type.getName() + "." + name);
        match.setAccessible(true);
        return match;
    }

    private static Object call(Method m, Object instance, Object... args) throws Throwable {
        try {
            return m.invoke(instance, args);
        } catch (InvocationTargetException error) {
            throw error.getCause();
        }
    }

    private static Object proxy(Class<?> type, InvocationHandler h) {
        return Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{ type }, h);
    }

    private static Object objectMethod(Object self, Method m, Object[] args) {
        if ("toString".equals(m.getName())) return "SyntheticFixtureProxy";
        if ("hashCode".equals(m.getName())) return System.identityHashCode(self);
        if ("equals".equals(m.getName())) return self == args[0];
        throw new AssertionError("Unexpected Kotlin callback " + m.getName());
    }

    private static Track track(File file, String wanted) throws Exception {
        MediaExtractor x = new MediaExtractor();
        try {
            x.setDataSource(file.getAbsolutePath());
            check(x.getTrackCount() == 2, "expected exactly two tracks");
            int track = -1;
            for (int i = 0; i < x.getTrackCount(); i++) {
                MediaFormat f = x.getTrackFormat(i);
                if (!wanted.equals(f.getString(MediaFormat.KEY_MIME))) continue;
                check(track < 0, "duplicate " + wanted);
                track = i;
                if (MediaFormat.MIMETYPE_VIDEO_AVC.equals(wanted)) {
                    check(f.getInteger(MediaFormat.KEY_WIDTH) == SIDE && f.getInteger(MediaFormat.KEY_HEIGHT) == SIDE, "encoded dimensions");
                    check(!f.containsKey(MediaFormat.KEY_ROTATION) || f.getInteger(MediaFormat.KEY_ROTATION) == 0, "unexpected rotation");
                }
            }
            check(track >= 0, "missing " + wanted);
            x.selectTrack(track);
            boolean isVideo = MediaFormat.MIMETYPE_VIDEO_AVC.equals(wanted);
            if (isVideo) check((x.getSampleFlags() & MediaExtractor.SAMPLE_FLAG_SYNC) != 0, "first AVC sample is not sync");
            Track stats = new Track();
            while (x.getSampleTrackIndex() >= 0) {
                long pts = x.getSampleTime();
                check(pts > stats.last && x.getSampleSize() > 0 && stats.samples < 1000, "bad sample " + wanted);
                if (stats.samples == 0) stats.first = pts;
                if (isVideo) check(Math.abs(pts - stats.samples * 1_000_000L / 30) <= 1000, "video PTS differs");
                stats.samples++;
                stats.last = pts;
                if (!x.advance()) break;
            }
            check(stats.samples > 0 && stats.first >= 0, "empty or negative PTS " + wanted);
            return stats;
        } finally {
            x.release();
        }
    }

    private static void mask(File file, long... times) throws Exception {
        MediaMetadataRetriever decoder = new MediaMetadataRetriever();
        try {
            decoder.setDataSource(file.getAbsolutePath());
            int[] pixels = new int[SIDE * SIDE];
            for (long at : times) {
                Bitmap b = decoder.getFrameAtTime(at, MediaMetadataRetriever.OPTION_CLOSEST);
                check(b != null, "decoded frame missing at " + at);
                try {
                    check(b.getWidth() == SIDE && b.getHeight() == SIDE, "wrong decoded size");
                    check(Color.red(b.getPixel(240, 240)) > 120, "black center control");
                    b.getPixels(pixels, 0, SIDE, 0, 0, SIDE, SIDE);
                    for (int y = 0; y < SIDE; y++) {
                        for (int x = 0; x < SIDE; x++) {
                            double dx = x - 239.5;
                            double dy = y - 239.5;
                            if (dx * dx + dy * dy < 240 * 240) continue;
                            int rgb = pixels[y * SIDE + x];
                            check(Color.red(rgb) <= 24 && Color.green(rgb) <= 24 && Color.blue(rgb) <= 24,
                                    "outside-mask decoded pixel");
                        }
                    }
                } finally {
                    b.recycle();
                }
            }
        } finally {
            decoder.release();
        }
    }

    private static void check(boolean ok, String reason) {
        if (!ok) throw new AssertionError(reason);
    }

    private static final class Track {
        long first = -1;
        long last = -1;
        int samples;
    }
}
