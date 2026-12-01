package local.tvcontinue;

import android.content.ContentResolver;
import android.database.Cursor;
import android.net.Uri;
import android.util.Log;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Reads what apps published to the TV provider. With READ_TV_LISTINGS (and not ACCESS_ALL_EPG_DATA, which only
 * system apps hold) a query sees every row marked searchable. Rules from CleanYourTV docs/watch-next.md: pass no
 * selection (the provider refuses one) and name the columns (some TVs fail on the default list).
 */
final class TvSource {
    static final String TAG = "TvContinue";
    private static final Uri WATCH_NEXT = Uri.parse("content://android.media.tv/watch_next_program");
    private static final Uri PREVIEW = Uri.parse("content://android.media.tv/preview_program");
    private static final Uri CHANNELS = Uri.parse("content://android.media.tv/channel");

    private static final String[] COMMON = {"package_name", "title", "episode_title", "season_display_number",
            "episode_display_number", "last_playback_position_millis", "duration_millis", "poster_art_uri",
            "poster_art_aspect_ratio", "thumbnail_uri", "intent_uri", "short_description", "author"};
    /** The columns the test app read successfully on this TV: the fallback if a fuller query fails. */
    private static final String[] BASIC = {"package_name", "title", "episode_title", "season_display_number",
            "episode_display_number", "last_playback_position_millis", "duration_millis", "poster_art_uri",
            "intent_uri"};
    private static final String[] WATCH_NEXT_EXTRA = {"watch_next_type", "last_engagement_time_utc_millis"};
    private static final String[] PREVIEW_EXTRA = {"channel_id", "weight"};
    /** TvContract.PreviewPrograms.ASPECT_RATIO_16_9. */
    private static final long ASPECT_16_9 = 0;

    static final class Result {
        final List<Item> watchNext = new ArrayList<>();
        final List<Item> preview = new ArrayList<>();
        final Map<Long, String> channels = new HashMap<>();
    }

    private TvSource() {
    }

    static Result read(ContentResolver cr) {
        Result r = new Result();
        r.watchNext.addAll(programs(cr, WATCH_NEXT, WATCH_NEXT_EXTRA, true));
        r.preview.addAll(programs(cr, PREVIEW, PREVIEW_EXTRA, false));
        try (Cursor c = cr.query(CHANNELS, new String[]{"_id", "display_name", "type"}, null, null, null)) {
            while (c != null && c.moveToNext()) {
                if ("TYPE_PREVIEW".equals(str(c, "type"))) r.channels.put(lng(c, "_id"), str(c, "display_name"));
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "channels unreadable: " + e.getClass().getSimpleName());
        }
        return r;
    }

    private static List<Item> programs(ContentResolver cr, Uri uri, String[] extra, boolean watchNext) {
        List<Item> out = new ArrayList<>();
        Cursor c = null;
        try {
            c = cr.query(uri, concat(COMMON, extra), null, null, null);
        } catch (SecurityException e) {
            throw e;
        } catch (RuntimeException e) {
            Log.w(TAG, uri.getLastPathSegment() + ": full query failed (" + e.getClass().getSimpleName() + "), retrying");
            try {
                c = cr.query(uri, concat(BASIC, extra), null, null, null);
            } catch (SecurityException e2) {
                throw e2;
            } catch (RuntimeException e2) {
                Log.w(TAG, uri.getLastPathSegment() + " unreadable: " + e2.getClass().getSimpleName());
            }
        }
        if (c == null) return out;
        try (Cursor cur = c) {
            int n = 0;
            while (cur.moveToNext()) {
                Item it = new Item();
                it.pkg = str(cur, "package_name");
                it.title = str(cur, "title");
                it.episodeTitle = str(cur, "episode_title");
                it.season = str(cur, "season_display_number");
                it.episode = str(cur, "episode_display_number");
                it.positionMs = lng(cur, "last_playback_position_millis");
                it.durationMs = lng(cur, "duration_millis");
                it.intentUri = str(cur, "intent_uri");
                it.description = str(cur, "short_description");
                it.author = str(cur, "author");
                String poster = str(cur, "poster_art_uri"), thumb = str(cur, "thumbnail_uri");
                long aspect = lng(cur, "poster_art_aspect_ratio");
                it.cardImage = !thumb.isEmpty() ? thumb : poster;
                it.backdropImage = aspect == ASPECT_16_9 || thumb.isEmpty() ? poster : thumb;
                if (watchNext) {
                    long type = lng(cur, "watch_next_type");
                    it.kind = type < 0 ? Item.CONTINUE : (int) type;
                    it.lastMs = lng(cur, "last_engagement_time_utc_millis");
                } else {
                    it.channelId = lng(cur, "channel_id");
                    it.weight = Math.max(0, lng(cur, "weight"));
                }
                if (it.title.isEmpty() || it.pkg.isEmpty()) continue;
                it.order = n++;
                out.add(it);
            }
        }
        return out;
    }

    private static String[] concat(String[] a, String[] b) {
        String[] out = new String[a.length + b.length];
        System.arraycopy(a, 0, out, 0, a.length);
        System.arraycopy(b, 0, out, a.length, b.length);
        return out;
    }

    private static String str(Cursor c, String col) {
        int i = c.getColumnIndex(col);
        if (i < 0 || c.isNull(i)) return "";
        String s = c.getString(i);
        return s == null ? "" : s.trim();
    }

    private static long lng(Cursor c, String col) {
        int i = c.getColumnIndex(col);
        return i < 0 || c.isNull(i) ? -1 : c.getLong(i);
    }
}
