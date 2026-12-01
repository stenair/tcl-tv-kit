package local.tvcontinue;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** One read of the TV into a {@link Rules.Model}, shared by the page and the launcher's provider. */
final class Catalog {
    /** Continue entries last watched longer ago than this are hidden (7plus and 10 return once used again). */
    static final int MAX_AGE_DAYS = 60;
    /** Not in the public SDK's Manifest.permission (it's a system API constant), but a normal runtime permission. */
    static final String READ_TV_LISTINGS = "android.permission.READ_TV_LISTINGS";
    private static final Object LOCK = new Object();
    private static final String PREFS = "continue";

    private Catalog() {
    }

    static Rules.Model load(Context c, List<String> order) {
        synchronized (LOCK) {
            if (c.checkSelfPermission(READ_TV_LISTINGS) != PackageManager.PERMISSION_GRANTED) {
                Rules.Model m = new Rules.Model();
                m.needsPermission = true;
                return m;
            }
            TvSource.Result r = TvSource.read(c.getContentResolver());
            SharedPreferences p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            Map<String, long[]> clock = Store.readClock(p.getString("clock", ""));
            boolean seeded = p.getBoolean("clock_seeded", false);
            Set<String> hidden = new HashSet<>(p.getStringSet("hidden", Collections.emptySet()));
            Rules.Model m = Rules.build(r.watchNext, r.preview, r.channels, order, labels(c, order), hidden, clock,
                    !seeded, System.currentTimeMillis(), MAX_AGE_DAYS);
            p.edit().putString("clock", Store.writeClock(clock)).putBoolean("clock_seeded", true).apply();
            return m;
        }
    }

    /** Remove from Continue: hides that episode here (the entry itself belongs to its app). */
    static void hide(Context c, Item it) {
        synchronized (LOCK) {
            SharedPreferences p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            Set<String> h = new HashSet<>(p.getStringSet("hidden", Collections.emptySet()));
            h.add(it.key());
            p.edit().putStringSet("hidden", h).apply();
        }
    }

    static Map<String, String> labels(Context c, List<String> order) {
        PackageManager pm = c.getPackageManager();
        Map<String, String> out = new HashMap<>();
        for (String pkg : order) {
            try {
                out.put(pkg, pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString());
            } catch (PackageManager.NameNotFoundException ignored) {
                // Not installed: it has no rows either, so it never shows.
            }
        }
        return out;
    }

    /** The apps' icons for the rail and the card chips, loaded off the main thread. */
    static Map<String, Drawable> icons(Context c, Rules.Model m) {
        PackageManager pm = c.getPackageManager();
        Map<String, Drawable> out = new HashMap<>();
        for (Rules.App a : m.apps) {
            try {
                out.put(a.pkg, pm.getApplicationIcon(a.pkg));
            } catch (PackageManager.NameNotFoundException ignored) {
                // Uninstalled since the read: no icon, the label still shows.
            }
        }
        return out;
    }
}
