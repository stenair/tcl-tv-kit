package local.tvcontinue;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/** The apps this page knows, in the owner's Home order, with their colours. Plain Java (unit-tested). */
final class Apps {
    static final String NETFLIX = "com.netflix.ninja";
    static final String YOUTUBE = "com.google.android.youtube.tv";
    static final String STREMIO = "com.stremio.one";
    static final String TIVIMATE = "ar.tvplayer.tv";
    static final String PRIME = "com.amazon.amazonvideo.livingroom";
    static final String NINE_NOW = "au.com.ninenow.ctv";
    static final String SEVEN_PLUS = "com.swm.live";
    static final String TEN = "au.com.tenplay";

    /**
     * The apps on Home, favourites then the More row. Only these are read, so the TCL browser's promotions and apps
     * that aren't on Home never show. The launcher can pass its own order (BrowseActivity.EXTRA_APPS).
     */
    static final List<String> HOME_ORDER = List.of(NETFLIX, YOUTUBE, STREMIO, TIVIMATE, PRIME, NINE_NOW, SEVEN_PLUS, TEN);

    /** The app's own lists in the order they're worth showing; lists not named here follow, oldest list first. */
    private static final Map<String, List<String>> PREFERRED_LISTS = Map.of(
            YOUTUBE, List.of("recommended for you", "subscriptions", "trending", "youtube music",
                    "free movies from youtube"));

    private Apps() {
    }

    /** Card and rail colour behind an app's artwork (the design brief's app colours). */
    static int colour(String pkg) {
        switch (pkg) {
            case NETFLIX: return 0xFF701B22;
            case YOUTUBE: return 0xFF3A3F48;
            case STREMIO: return 0xFF43307A;
            case TIVIMATE: return 0xFF1D5262;
            case PRIME: return 0xFF1E4072;
            case NINE_NOW: return 0xFF1F6390;
            case SEVEN_PLUS: return 0xFF8A3B1F;
            case TEN: return 0xFF3F5E2B;
            default: return 0xFF2A2F38;
        }
    }

    /** Where a list goes among the app's lists: lower first. */
    static int preference(String pkg, String listName) {
        List<String> p = PREFERRED_LISTS.get(pkg);
        if (p == null) return 0;
        int i = p.indexOf(listName.trim().toLowerCase(Locale.ROOT));
        return i < 0 ? p.size() : i;
    }
}
