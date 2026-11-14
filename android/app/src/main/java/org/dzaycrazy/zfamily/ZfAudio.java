package org.dzaycrazy.zfamily;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.media.MediaRecorder;
import android.net.Uri;
import android.os.Build;
import android.os.SystemClock;

import java.io.File;
import java.util.HashMap;
import java.util.Map;

/**
 * Phát nhạc nghe thử / tin nhắn thoại (MediaPlayer, tải qua HTTPS có Cookie phiên) + ghi âm tin nhắn thoại (MediaRecorder, AAC .m4a).
 * Mọi hàm gọi từ luồng nền của Rust → khoá `synchronized` để không giẫm nhau.
 */
final class ZfAudio {
    private ZfAudio() {}

    private static MediaPlayer player;
    private static boolean prepared;

    // ── phát ──
    static synchronized void play(Context ctx, String url, String cookie) throws Exception {
        if (!url.startsWith("https://")) throw new RuntimeException("Chỉ phát từ địa chỉ HTTPS");
        stop();
        final MediaPlayer p = new MediaPlayer();
        player = p;
        prepared = false;
        p.setAudioAttributes(new AudioAttributes.Builder()
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .setUsage(AudioAttributes.USAGE_MEDIA).build());
        Map<String, String> headers = new HashMap<>();
        if (cookie != null && !cookie.isEmpty()) headers.put("Cookie", cookie);
        p.setDataSource(ctx, Uri.parse(url), headers);
        p.setOnPreparedListener(mp -> {
            synchronized (ZfAudio.class) {
                if (player != mp) return;
                prepared = true;
                mp.start();
            }
        });
        p.setOnCompletionListener(mp -> {
            synchronized (ZfAudio.class) { if (player == mp) { release(); } }
            MainActivity.emit("audio_done", "");
        });
        p.setOnErrorListener((mp, what, extra) -> {
            synchronized (ZfAudio.class) { if (player == mp) { release(); } }
            MainActivity.emit("audio_error", "Không phát được âm thanh");
            return true;
        });
        p.prepareAsync();
    }

    static synchronized String toggle() {
        if (player == null || !prepared) return "idle";
        try {
            if (player.isPlaying()) { player.pause(); return "paused"; }
            player.start();
            return "playing";
        } catch (IllegalStateException e) {
            release();
            return "idle";
        }
    }

    static synchronized void stop() { release(); }

    private static void release() {
        if (player != null) {
            try { player.release(); } catch (Exception ignored) { }
            player = null;
        }
        prepared = false;
    }

    // ── ghi âm ──
    private static MediaRecorder rec;
    private static File recFile;
    private static long recStartedAt;
    private static final long MAX_BYTES = 20L * 1024 * 1024; // máy chủ nhận tới 25 MB (dạng base64 +33%) → giữ ≤ 20 MB
    private static final int MAX_MS = 10 * 60 * 1000;

    static synchronized void recStart(Context ctx) throws Exception {
        recCancel();
        File f = new File(ctx.getCacheDir(), "voice_" + System.currentTimeMillis() + ".m4a");
        MediaRecorder r = Build.VERSION.SDK_INT >= 31 ? new MediaRecorder(ctx) : new MediaRecorder();
        try {
            r.setAudioSource(MediaRecorder.AudioSource.MIC);
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            r.setAudioEncodingBitRate(64000);
            r.setAudioSamplingRate(44100);
            r.setMaxFileSize(MAX_BYTES);
            r.setMaxDuration(MAX_MS);
            r.setOutputFile(f.getAbsolutePath());
            r.setOnInfoListener((mr, what, extra) -> {
                if (what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_FILESIZE_REACHED
                        || what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED) {
                    MainActivity.emit("rec_limit", "");
                }
            });
            r.prepare();
            r.start();
        } catch (Exception e) {
            try { r.release(); } catch (Exception ignored) { }
            f.delete();
            throw new RuntimeException("Không bật được micro: " + e.getMessage());
        }
        rec = r;
        recFile = f;
        recStartedAt = SystemClock.elapsedRealtime();
    }

    /** "<đường tệp>|<mili giây>" — hoặc "|0" nếu ghi hỏng / quá ngắn */
    static synchronized String recStop() {
        if (rec == null) return "|0";
        long ms = SystemClock.elapsedRealtime() - recStartedAt;
        File f = recFile;
        try {
            rec.stop();
        } catch (RuntimeException e) { // dừng quá sớm: không có dữ liệu
            f.delete();
            f = null;
        } finally {
            try { rec.release(); } catch (Exception ignored) { }
            rec = null;
            recFile = null;
        }
        return f == null ? "|0" : f.getAbsolutePath() + "|" + ms;
    }

    static synchronized void recCancel() {
        if (rec == null) return;
        try { rec.stop(); } catch (RuntimeException ignored) { }
        try { rec.release(); } catch (Exception ignored) { }
        if (recFile != null) recFile.delete();
        rec = null;
        recFile = null;
    }
}
