package local.tvcontinue;

import java.util.Locale;

/**
 * One card: an entry an app published to the TV, reduced to what the page shows. Plain Java, so {@link Rules} can be
 * unit-tested on the PC.
 */
final class Item {
    /** Watch Next types (TvContract.WatchNextPrograms.WATCH_NEXT_TYPE_*), then this app's own kinds. */
    static final int CONTINUE = 0, NEXT = 1, NEW = 2, WATCHLIST = 3, LIST = 10, OPEN = 11;

    String pkg = "";
    int kind = LIST;
    String title = "", episodeTitle = "", season = "", episode = "", author = "", description = "";
    /** Milliseconds; -1 when the app didn't say. */
    long positionMs = -1, durationMs = -1, lastMs = -1;
    String cardImage = "", backdropImage = "", intentUri = "";
    /** The app's own list (preview channel) this came from; empty for Watch Next entries. */
    String listName = "";
    long channelId = -1, weight;
    /** Position in the TV provider's answer: the tie-breaker that keeps an app's own order. */
    int order;

    /** The same episode across reads: what Remove hides and what the clock for undated lists tracks. */
    String key() {
        return clean(pkg + "|" + title + "|" + season + "|" + episode + "|" + episodeTitle);
    }

    /** The show: Continue keeps only the newest card per show. */
    String showKey() {
        return clean(pkg + "|" + title.trim().toLowerCase(Locale.ROOT));
    }

    /** Fraction watched, 0 to 1, or -1 when unknown. */
    float progress() {
        if (positionMs < 0 || durationMs <= 0) return -1;
        return Math.min(1f, (float) positionMs / durationMs);
    }

    /** Tabs and line breaks would break the saved state's format (see {@link Store}). */
    private static String clean(String s) {
        return s.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ');
    }
}
