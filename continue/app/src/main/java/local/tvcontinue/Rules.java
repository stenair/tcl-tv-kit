package local.tvcontinue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * What shows, in what order, with what words: everything between the TV provider's rows and the page. Plain Java, so
 * it's unit-tested on the PC (RulesTest).
 */
final class Rules {
    static final long MINUTE = 60_000L, DAY = 86_400_000L;
    /** Watched this much or more: finished, so not shown under Continue. */
    static final float DONE = 0.95f;
    /** Shorter than this: a trailer or a clip (Stremio publishes a few), not something to continue. */
    static final long MIN_DURATION = 3 * MINUTE;
    /** How far back the first read dates an undated list's entries, so they don't jump ahead of today's viewing. */
    static final long FIRST_SEEN_AGE = 3 * DAY;
    static final int ALL_CONTINUE_MAX = 12;
    static final String CONTINUE_LABEL = "Continue watching";

    /** One row on the page: a label and its cards. */
    static final class Row {
        final String label;
        /** The row's app, or null for the mixed Continue row on All. */
        final String pkg;
        final List<Item> items;
        final boolean continueRow;

        Row(String label, String pkg, List<Item> items, boolean continueRow) {
            this.label = label;
            this.pkg = pkg;
            this.items = items;
            this.continueRow = continueRow;
        }
    }

    /** One app in the rail: its Continue entries and its own lists. */
    static final class App {
        final String pkg, label;
        final List<Item> cont = new ArrayList<>();
        final List<Row> lists = new ArrayList<>();

        App(String pkg, String label) {
            this.pkg = pkg;
            this.label = label;
        }
    }

    /** Everything one read of the TV gives, ready to draw. */
    static final class Model {
        /** Apps in Home order, only those with something to show. */
        final List<App> apps = new ArrayList<>();
        /** Continue across every app, newest first. */
        List<Item> continueAll = new ArrayList<>();
        /** READ_TV_LISTINGS isn't granted: the page says how to grant it. */
        boolean needsPermission;

        App app(String pkg) {
            if (pkg == null) return null;
            for (App a : apps) if (a.pkg.equals(pkg)) return a;
            return null;
        }

        /** Changes whenever what the page would draw changes; equal strings mean nothing to redraw. */
        String signature() {
            StringBuilder sb = new StringBuilder(needsPermission ? "P" : "-");
            for (Item it : continueAll) sb.append(it.key()).append(':').append(it.positionMs).append(';');
            for (App a : apps) {
                sb.append('#').append(a.pkg);
                for (Row r : a.lists) {
                    sb.append('/').append(r.label).append(r.items.size());
                    if (!r.items.isEmpty()) sb.append(r.items.get(0).key());
                }
            }
            return sb.toString();
        }
    }

    private Rules() {
    }

    /**
     * Builds the page's model.
     *
     * @param watchNext Watch Next rows (kind = their watch_next_type)
     * @param preview   preview programs (the apps' own lists), with their channel ids
     * @param channels  preview channel id to its name
     * @param order     the apps to show, in rail order; rows from other apps are ignored
     * @param hidden    keys the owner removed from Continue
     * @param clock     state for lists without dates (key to {position, time}), updated in place
     * @param firstRun  the clock has never run: date its entries a few days back, in the app's order
     */
    static Model build(List<Item> watchNext, List<Item> preview, Map<Long, String> channels, List<String> order,
                       Map<String, String> labels, Set<String> hidden, Map<String, long[]> clock, boolean firstRun,
                       long now, int maxAgeDays) {
        Set<String> allowed = new HashSet<>(order);
        List<Item> cont = new ArrayList<>();
        Map<String, List<Item>> extra = new LinkedHashMap<>();
        for (Item it : watchNext) {
            if (!allowed.contains(it.pkg)) continue;
            if (it.kind == Item.CONTINUE || it.kind == Item.NEXT) {
                cont.add(it);
            } else if (it.kind == Item.NEW || it.kind == Item.WATCHLIST) {
                it.listName = it.kind == Item.NEW ? "New for you" : "Watchlist";
                extra.computeIfAbsent(it.pkg + "\n" + it.listName, k -> new ArrayList<>()).add(it);
            }
        }

        List<Item> undated = new ArrayList<>();
        Map<String, List<Item>> lists = new LinkedHashMap<>();
        for (Item it : preview) {
            if (!allowed.contains(it.pkg)) continue;
            String name = channels.get(it.channelId);
            it.listName = name == null ? "" : name.trim();
            if (isContinueList(it.listName)) {
                // Stremio keeps its Continue Watching as one of its own lists, with progress but no dates.
                it.kind = it.positionMs > 0 ? Item.CONTINUE : Item.NEXT;
                undated.add(it);
            } else {
                it.kind = Item.LIST;
                lists.computeIfAbsent(it.pkg + "\n" + it.channelId, k -> new ArrayList<>()).add(it);
            }
        }
        undated.sort(Rules::byWeight);
        stampUndated(undated, clock, now, firstRun, allowed);
        cont.addAll(undated);

        Model m = new Model();
        m.continueAll = continueItems(cont, hidden, now, maxAgeDays);
        for (String pkg : order) {
            if (m.app(pkg) != null) continue;
            App a = new App(pkg, labels.containsKey(pkg) ? labels.get(pkg) : pkg);
            for (Item it : m.continueAll) if (it.pkg.equals(pkg)) a.cont.add(it);

            List<List<Item>> mine = new ArrayList<>();
            for (Map.Entry<String, List<Item>> e : lists.entrySet()) {
                if (e.getKey().startsWith(pkg + "\n")) mine.add(e.getValue());
            }
            mine.sort((x, y) -> {
                int px = Apps.preference(pkg, x.get(0).listName), py = Apps.preference(pkg, y.get(0).listName);
                if (px != py) return Integer.compare(px, py);
                return Long.compare(x.get(0).channelId, y.get(0).channelId);
            });
            for (List<Item> l : mine) {
                l.sort(Rules::byWeight);
                a.lists.add(new Row(rowLabel(l.get(0).listName, a.label), pkg, l, false));
            }
            for (Map.Entry<String, List<Item>> e : extra.entrySet()) {
                if (!e.getKey().startsWith(pkg + "\n")) continue;
                List<Item> l = e.getValue();
                l.sort(Rules::byRecency);
                a.lists.add(new Row(rowLabel(l.get(0).listName, a.label), pkg, l, false));
            }
            if (!a.cont.isEmpty() || !a.lists.isEmpty()) m.apps.add(a);
        }
        return m;
    }

    /** A preview list that's really a Continue list (Stremio's "Continue Watching"). */
    static boolean isContinueList(String name) {
        return name.trim().toLowerCase(Locale.ROOT).startsWith("continue");
    }

    /**
     * Continue entries worth showing, newest first, one per show: not removed, not finished, not a clip, and watched
     * within maxAgeDays (entries without a date are kept).
     */
    static List<Item> continueItems(List<Item> rows, Set<String> hidden, long now, int maxAgeDays) {
        Map<String, Item> newest = new LinkedHashMap<>();
        for (Item it : rows) {
            if (it.kind != Item.CONTINUE && it.kind != Item.NEXT) continue;
            if (hidden.contains(it.key())) continue;
            if (it.durationMs > 0 && it.durationMs < MIN_DURATION) continue;
            if (it.kind == Item.CONTINUE && it.progress() >= DONE) continue;
            if (it.lastMs > 0 && now - it.lastMs > maxAgeDays * DAY) continue;
            Item prev = newest.get(it.showKey());
            if (prev == null || byRecency(it, prev) < 0) newest.put(it.showKey(), it);
        }
        List<Item> out = new ArrayList<>(newest.values());
        out.sort(Rules::byRecency);
        return out;
    }

    /**
     * Gives entries from a list without dates the time this app first saw them, or saw their progress change, so they
     * can be sorted among other apps. The first run keeps the app's own order, dated a few days back. Only the apps in
     * {@code scope} were read this time: entries of other apps keep their dates (a Resume read for one app must not
     * wipe Stremio's).
     */
    static void stampUndated(List<Item> items, Map<String, long[]> clock, long now, boolean firstRun,
                             Set<String> scope) {
        Map<String, long[]> seen = new HashMap<>();
        for (int i = 0; i < items.size(); i++) {
            Item it = items.get(i);
            long[] prev = clock.get(it.key());
            long t;
            if (prev == null) t = firstRun ? now - FIRST_SEEN_AGE - i * MINUTE : now;
            else if (prev[0] != it.positionMs) t = now;
            else t = prev[1];
            it.lastMs = t;
            seen.put(it.key(), new long[]{it.positionMs, t});
        }
        clock.keySet().removeIf(k -> {
            int bar = k.indexOf('|');
            return bar > 0 && scope.contains(k.substring(0, bar)) && !seen.containsKey(k);
        });
        clock.putAll(seen);
    }

    /** Newest first; equal times keep the provider's order. */
    static int byRecency(Item a, Item b) {
        if (a.lastMs != b.lastMs) return Long.compare(b.lastMs, a.lastMs);
        return Integer.compare(a.order, b.order);
    }

    /** The app's own ranking (weight, higher first), then the provider's order. */
    static int byWeight(Item a, Item b) {
        if (a.weight != b.weight) return Long.compare(b.weight, a.weight);
        return Integer.compare(a.order, b.order);
    }

    /**
     * The rows for the rail's choice. All (pkg null): Continue across apps (at most 12), then each app's first list.
     * One app: its Continue, all its lists, and an "Open <app>" card at the end of the first row.
     */
    static List<Row> view(Model m, String pkg) {
        List<Row> out = new ArrayList<>();
        App a = m.app(pkg);
        if (a == null) {
            if (!m.continueAll.isEmpty()) {
                List<Item> head = m.continueAll.subList(0, Math.min(ALL_CONTINUE_MAX, m.continueAll.size()));
                out.add(new Row(CONTINUE_LABEL, null, new ArrayList<>(head), true));
            }
            for (App x : m.apps) if (!x.lists.isEmpty()) out.add(x.lists.get(0));
            return out;
        }
        if (!a.cont.isEmpty()) out.add(new Row(CONTINUE_LABEL, a.pkg, a.cont, true));
        out.addAll(a.lists);
        Item open = new Item();
        open.pkg = a.pkg;
        open.kind = Item.OPEN;
        open.title = "Open " + a.label;
        if (out.isEmpty()) {
            out.add(new Row(a.label, a.pkg, List.of(open), false));
        } else {
            Row first = out.get(0);
            List<Item> items = new ArrayList<>(first.items);
            items.add(open);
            out.set(0, new Row(first.label, first.pkg, items, first.continueRow));
        }
        return out;
    }

    /** A list's row label: "Prime Video" stays as it is; "Trending" becomes "Trending · YouTube". */
    static String rowLabel(String listName, String appLabel) {
        if (listName.isEmpty()) return appLabel;
        if (listName.toLowerCase(Locale.ROOT).contains(appLabel.toLowerCase(Locale.ROOT))) return listName;
        return listName + " · " + appLabel;
    }

    /** "S1 · E3", "E3" or "". */
    static String seasonEpisode(Item it) {
        String s = it.season.trim(), e = it.episode.trim();
        if (!s.isEmpty() && !e.isEmpty()) return "S" + s + " · E" + e;
        if (!e.isEmpty()) return "E" + e;
        return "";
    }

    /** "23 min", "1 h", "1 h 5 min". */
    static String minutes(long ms) {
        long min = Math.max(1, Math.round(ms / (double) MINUTE));
        if (min < 60) return min + " min";
        long h = min / 60, r = min % 60;
        return r == 0 ? h + " h" : h + " h " + r + " min";
    }

    /** "23 min left", or "" when the app didn't give position and duration. */
    static String timeLeft(Item it) {
        if (it.positionMs < 0 || it.durationMs <= 0) return "";
        long left = it.durationMs - it.positionMs;
        if (left < MINUTE) return "Less than a minute left";
        return minutes(left) + " left";
    }

    /** The small line under a card's title. */
    static String subline(Item it) {
        switch (it.kind) {
            case Item.CONTINUE:
                return join(seasonEpisode(it), timeLeft(it));
            case Item.NEXT: {
                String se = seasonEpisode(it);
                return se.isEmpty() ? "Up next" : "Next: " + se;
            }
            case Item.OPEN:
                return "";
            default: {
                String who = !it.author.isEmpty() ? it.author
                        : !it.episodeTitle.isEmpty() ? it.episodeTitle
                        : !seasonEpisode(it).isEmpty() ? seasonEpisode(it) : leadOf(it.description);
                return join(who, it.durationMs > 0 ? minutes(it.durationMs) : "");
            }
        }
    }

    /**
     * The first part of a short description, when it reads like a name: YouTube puts "Channel • 2 years ago" there
     * and leaves the author column empty. Longer text is a synopsis, not a name, and gives "".
     */
    static String leadOf(String description) {
        String d = description.trim();
        for (String sep : new String[]{" • ", " · ", " | ", "\n"}) {
            int i = d.indexOf(sep);
            if (i > 0) d = d.substring(0, i).trim();
        }
        return d.length() <= 40 ? d : "";
    }

    /** The line under the big title at the top: more detail than a card has room for. */
    static String heroLine(Item it) {
        switch (it.kind) {
            case Item.CONTINUE:
                return join(seasonEpisode(it), it.episodeTitle, timeLeft(it));
            case Item.NEXT: {
                String se = seasonEpisode(it);
                return join(se.isEmpty() ? "Up next" : "Next: " + se, it.episodeTitle);
            }
            default:
                return subline(it);
        }
    }

    /** Non-empty parts joined with " · ". */
    static String join(String... parts) {
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (p == null || p.trim().isEmpty()) continue;
            if (sb.length() > 0) sb.append(" · ");
            sb.append(p.trim());
        }
        return sb.toString();
    }
}
