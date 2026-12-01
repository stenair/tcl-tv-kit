package local.tvcontinue;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.util.LruCache;
import android.widget.ImageView;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Artwork for the cards and the backdrop: only the addresses the apps themselves published (https, or an app's own
 * content provider). Scaled down once, kept in memory and in a small disk cache, so a second visit doesn't download.
 */
final class Posters {
    private static final long DISK_MAX = 40L << 20, DISK_TRIM_TO = 32L << 20;
    private static final int MAX_DOWNLOAD = 8 << 20;
    /** Holds the application context only, which lives as long as the process anyway. */
    @SuppressLint("StaticFieldLeak")
    private static Posters instance;

    private final Context app;
    private final File dir;
    private final LruCache<String, Bitmap> memory;
    private final ExecutorService pool = Executors.newFixedThreadPool(3);
    private final Handler ui = new Handler(Looper.getMainLooper());
    private long lastTrim;

    static synchronized Posters get(Context c) {
        if (instance == null) instance = new Posters(c.getApplicationContext());
        return instance;
    }

    private Posters(Context c) {
        app = c;
        dir = new File(c.getCacheDir(), "posters");
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        int kb = (int) (Runtime.getRuntime().maxMemory() / 1024 / 8);
        memory = new LruCache<String, Bitmap>(kb) {
            @Override
            protected int sizeOf(String key, Bitmap b) {
                return b.getByteCount() / 1024;
            }
        };
    }

    /**
     * Shows the first of the addresses that loads, at most widthPx wide; a fade-in when it wasn't already in memory.
     * Later addresses are fallbacks (an entry's other artwork).
     */
    void load(ImageView v, int widthPx, String... urls) {
        List<String> candidates = candidates(urls);
        String key = candidates.isEmpty() ? "" : widthPx + "@" + candidates.get(0);
        v.setTag(R.id.poster_key, key);
        if (candidates.isEmpty()) {
            v.setImageDrawable(null);
            return;
        }
        Bitmap cached = memory.get(key);
        if (cached != null) {
            v.setImageBitmap(cached);
            v.setAlpha(1f);
            return;
        }
        v.setImageDrawable(null);
        pool.execute(() -> {
            Bitmap b = null;
            try {
                b = fetch(candidates, widthPx, key);
            } catch (Exception | OutOfMemoryError e) {
                Log.w(TvSource.TAG, "artwork failed: " + e.getClass().getSimpleName());
            }
            if (b == null) return;
            memory.put(key, b);
            Bitmap shown = b;
            ui.post(() -> {
                if (!key.equals(v.getTag(R.id.poster_key))) return;
                v.setImageBitmap(shown);
                v.setAlpha(0f);
                v.animate().alpha(1f).setDuration(180).start();
            });
        });
    }

    /**
     * Page 2 closed: let go of the decoded artwork (tens of MB) rather than hold it in a background process all day.
     * The scaled files stay on disk, so the next visit decodes them without downloading.
     */
    void releaseMemory() {
        memory.evictAll();
    }

    /** A YouTube thumbnail address: i.ytimg.com/vi/VIDEO_ID/<any variant>. */
    private static final Pattern YOUTUBE_THUMB = Pattern.compile("^https://i\\d*\\.ytimg\\.com/vi(?:_webp)?/([^/?#]+)/");

    /**
     * The addresses to try, in order, without blanks or repeats. YouTube's larger thumbnails (maxresdefault, hq720,
     * signed ones that expire) don't exist for every video (the server answers 404), so the standard hqdefault of the
     * same video follows each one; every video has it.
     */
    static List<String> candidates(String... urls) {
        List<String> out = new ArrayList<>();
        for (String u : urls) {
            if (u == null || u.isEmpty() || out.contains(u)) continue;
            out.add(u);
            Matcher m = YOUTUBE_THUMB.matcher(u);
            if (m.find()) {
                String hq = "https://i.ytimg.com/vi/" + m.group(1) + "/hqdefault.jpg";
                if (!out.contains(hq)) out.add(hq);
            }
        }
        return out;
    }

    private Bitmap fetch(List<String> urls, int widthPx, String key) throws IOException {
        File f = new File(dir, sha1(key) + ".jpg");
        if (f.isFile()) {
            //noinspection ResultOfMethodCallIgnored
            f.setLastModified(System.currentTimeMillis());
            Bitmap b = BitmapFactory.decodeFile(f.getPath());
            if (b != null) return b;
        }
        byte[] data = null;
        for (String url : urls) {
            data = download(url);
            if (data != null) break;
        }
        if (data == null) return null;
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(data, 0, data.length, bounds);
        if (bounds.outWidth <= 0) return null;
        int sample = 1;
        while (bounds.outWidth / (sample * 2) >= widthPx) sample *= 2;
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inSampleSize = sample;
        Bitmap b = BitmapFactory.decodeByteArray(data, 0, data.length, o);
        if (b == null) return null;
        if (b.getWidth() > widthPx) {
            int h = Math.max(1, Math.round(b.getHeight() * (widthPx / (float) b.getWidth())));
            Bitmap s = Bitmap.createScaledBitmap(b, widthPx, h, true);
            if (s != b) b.recycle();
            b = s;
        }
        File tmp = new File(dir, f.getName() + ".tmp");
        try (OutputStream out = new FileOutputStream(tmp)) {
            b.compress(Bitmap.CompressFormat.JPEG, 85, out);
        }
        if (!tmp.renameTo(f)) //noinspection ResultOfMethodCallIgnored
            tmp.delete();
        trim();
        return b;
    }

    private byte[] download(String url) throws IOException {
        Uri u = Uri.parse(url);
        String scheme = u.getScheme() == null ? "" : u.getScheme();
        HttpURLConnection con = null;
        InputStream in;
        if ("https".equalsIgnoreCase(scheme)) {
            con = (HttpURLConnection) new URL(url).openConnection();
            con.setConnectTimeout(6000);
            con.setReadTimeout(8000);
            int code = con.getResponseCode();
            if (code != HttpURLConnection.HTTP_OK) {
                Log.i(TvSource.TAG, "artwork HTTP " + code + " from " + u.getHost() + " (" + u.getLastPathSegment() + ")");
                con.disconnect();
                return null;
            }
            in = con.getInputStream();
        } else if ("content".equals(scheme) || "android.resource".equals(scheme)) {
            in = app.getContentResolver().openInputStream(u);
        } else {
            return null;
        }
        if (in == null) return null;
        try (InputStream is = in) {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int n, total = 0;
            while ((n = is.read(buf)) > 0) {
                total += n;
                if (total > MAX_DOWNLOAD) return null;
                bo.write(buf, 0, n);
            }
            return bo.toByteArray();
        } finally {
            if (con != null) con.disconnect();
        }
    }

    /** Oldest-used files go first once the folder passes 40 MB; checked at most every 30 seconds. */
    private synchronized void trim() {
        long now = System.currentTimeMillis();
        if (now - lastTrim < 30_000) return;
        lastTrim = now;
        File[] files = dir.listFiles();
        if (files == null) return;
        long total = 0;
        long[][] byAge = new long[files.length][2];
        for (int i = 0; i < files.length; i++) {
            total += files[i].length();
            byAge[i][0] = files[i].lastModified();
            byAge[i][1] = i;
        }
        if (total <= DISK_MAX) return;
        Arrays.sort(byAge, (a, b) -> Long.compare(a[0], b[0]));
        for (long[] e : byAge) {
            if (total <= DISK_TRIM_TO) break;
            File x = files[(int) e[1]];
            total -= x.length();
            //noinspection ResultOfMethodCallIgnored
            x.delete();
        }
    }

    private static String sha1(String s) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-1").digest(s.getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder();
            for (byte x : d) sb.append(String.format("%02x", x));
            return sb.toString();
        } catch (Exception e) {
            return Integer.toHexString(s.hashCode());
        }
    }
}
