package local.tvcontinue;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.Test;

public class RulesTest {
    private static final long NOW = 1_800_000_000_000L;
    private static final long MIN = Rules.MINUTE, DAY = Rules.DAY;
    private static final List<String> ORDER = Apps.HOME_ORDER;
    private static final Map<String, String> LABELS = new HashMap<>();

    static {
        LABELS.put(Apps.NETFLIX, "Netflix");
        LABELS.put(Apps.YOUTUBE, "YouTube");
        LABELS.put(Apps.STREMIO, "Stremio");
        LABELS.put(Apps.PRIME, "Prime Video");
        LABELS.put(Apps.NINE_NOW, "9Now");
        LABELS.put(Apps.SEVEN_PLUS, "7plus");
    }

    private static int counter;

    private static Item wn(String pkg, String title, int kind, long posMin, long durMin, long minutesAgo) {
        Item it = new Item();
        it.pkg = pkg;
        it.title = title;
        it.kind = kind;
        it.positionMs = posMin * MIN;
        it.durationMs = durMin * MIN;
        it.lastMs = NOW - minutesAgo * MIN;
        it.order = counter++;
        return it;
    }

    private static Item pp(String pkg, long channel, String title, long weight) {
        Item it = new Item();
        it.pkg = pkg;
        it.channelId = channel;
        it.title = title;
        it.weight = weight;
        it.order = counter++;
        return it;
    }

    private static Item stremio(String title, String episode, long posMin, long durMin) {
        Item it = pp(Apps.STREMIO, 50, title, 0);
        it.season = "1";
        it.episode = episode;
        it.positionMs = posMin * MIN;
        it.durationMs = durMin * MIN;
        return it;
    }

    private static Rules.Model build(List<Item> wn, List<Item> pp, Map<Long, String> channels, Set<String> hidden,
                                     Map<String, long[]> clock, boolean firstRun, long now) {
        return Rules.build(wn, pp, channels, ORDER, LABELS, hidden, clock, firstRun, now, 60);
    }

    private static List<String> titles(List<Item> items) {
        List<String> out = new ArrayList<>();
        for (Item it : items) out.add(it.title);
        return out;
    }

    @Test
    public void hidesFinishedOldClipsRemovedAndOtherApps() {
        Item keep = wn(Apps.NETFLIX, "Keep", Item.CONTINUE, 2, 25, 10);
        Item done = wn(Apps.NETFLIX, "Done", Item.CONTINUE, 24, 25, 20);
        Item old = wn(Apps.SEVEN_PLUS, "Old", Item.CONTINUE, 20, 79, 61L * 24 * 60);
        Item clip = wn(Apps.PRIME, "Clip", Item.CONTINUE, 0, 2, 30);
        Item removed = wn(Apps.PRIME, "Removed", Item.CONTINUE, 10, 50, 40);
        Item promo = wn("com.tcl.browser", "Promo", Item.CONTINUE, 1, 30, 1);
        Set<String> hidden = new HashSet<>(List.of(removed.key()));
        Rules.Model m = build(List.of(keep, done, old, clip, removed, promo), List.of(), Map.of(), hidden,
                new HashMap<>(), true, NOW);
        assertEquals(List.of("Keep"), titles(m.continueAll));
    }

    @Test
    public void keepsNewestEntryPerShowAndSortsNewestFirstAcrossApps() {
        Item olderEp = wn(Apps.NETFLIX, "Show", Item.CONTINUE, 5, 50, 300);
        Item newerEp = wn(Apps.NETFLIX, "show ", Item.NEXT, 0, 50, 100);
        Item prime = wn(Apps.PRIME, "Film", Item.CONTINUE, 30, 120, 50);
        Item tie1 = wn(Apps.PRIME, "Tie A", Item.CONTINUE, 1, 40, 500);
        Item tie2 = wn(Apps.NETFLIX, "Tie B", Item.CONTINUE, 1, 40, 500);
        Rules.Model m = build(List.of(olderEp, newerEp, prime, tie1, tie2), List.of(), Map.of(), Set.of(),
                new HashMap<>(), true, NOW);
        assertEquals(List.of("Film", "show ", "Tie A", "Tie B"), titles(m.continueAll));
        assertEquals(Item.NEXT, m.continueAll.get(1).kind);
    }

    @Test
    public void stremioContinueListIsDatedByThisApp() {
        Map<Long, String> channels = Map.of(50L, "Continue Watching", 51L, "Library - Series");
        Item a = stremio("A", "2", 10, 45);
        Item b = stremio("B", "4", 0, 23);
        Item trailer = stremio("T", "1", 0, 1);
        Item lib = pp(Apps.STREMIO, 51, "Lib", 0);
        Item netflixToday = wn(Apps.NETFLIX, "Today", Item.CONTINUE, 2, 25, 5);
        Map<String, long[]> clock = new HashMap<>();

        // First run: Stremio's own order, dated a few days back, so today's Netflix stays first.
        Rules.Model m = build(List.of(netflixToday), List.of(a, b, trailer, lib), channels, Set.of(), clock, true, NOW);
        assertEquals(List.of("Today", "A", "B"), titles(m.continueAll));
        assertEquals(Item.CONTINUE, a.kind);
        assertEquals(Item.NEXT, b.kind);
        assertEquals("Next: S1 · E4", Rules.subline(b));
        Rules.App s = m.app(Apps.STREMIO);
        assertNotNull(s);
        assertEquals(1, s.lists.size());
        assertEquals("Library - Series · Stremio", s.lists.get(0).label);

        // Later: B's progress changed, so B is now the newest; A keeps its date; a new entry is dated now.
        long later = NOW + 2 * 60 * MIN;
        Item a2 = stremio("A", "2", 10, 45);
        Item b2 = stremio("B", "4", 3, 23);
        Item c2 = stremio("C", "1", 1, 30);
        a2.order = 0;
        b2.order = 1;
        c2.order = 2;
        Rules.Model m2 = build(List.of(netflixToday), List.of(a2, b2, c2), channels, Set.of(), clock, false, later);
        assertEquals(List.of("B", "C", "Today", "A"), titles(m2.continueAll));
        assertEquals(later, b2.lastMs);
        assertEquals(a.lastMs, a2.lastMs);
        assertEquals(3, clock.size());

        // A read of Netflix alone (Resume from Netflix's tile) leaves Stremio's dates alone.
        Map<String, long[]> before = new HashMap<>(clock);
        Rules.build(List.of(netflixToday), List.of(), channels, List.of(Apps.NETFLIX), LABELS, Set.of(), clock, false,
                later + MIN, 60);
        assertEquals(before.keySet(), clock.keySet());
        assertEquals(before.get(b2.key())[1], clock.get(b2.key())[1]);
    }

    @Test
    public void appsWithNothingToShowAreLeftOutAndListsFollowPreference() {
        Map<Long, String> channels = Map.of(1L, "Trending", 2L, "Recommended for you", 3L, "Subscriptions",
                4L, "9Now TV Shows", 5L, "Prime Video");
        Item trending = pp(Apps.YOUTUBE, 1, "T1", 0);
        Item rec1 = pp(Apps.YOUTUBE, 2, "R1", 1);
        Item rec2 = pp(Apps.YOUTUBE, 2, "R2", 5);
        Item subs = pp(Apps.YOUTUBE, 3, "S1", 0);
        Item prime = pp(Apps.PRIME, 5, "P1", 0);
        Rules.Model m = build(List.of(), List.of(trending, rec1, rec2, subs, prime), channels, Set.of(),
                new HashMap<>(), true, NOW);
        List<String> apps = new ArrayList<>();
        for (Rules.App a : m.apps) apps.add(a.pkg);
        assertEquals(List.of(Apps.YOUTUBE, Apps.PRIME), apps);
        Rules.App yt = m.app(Apps.YOUTUBE);
        assertEquals("Recommended for you · YouTube", yt.lists.get(0).label);
        assertEquals(List.of("R2", "R1"), titles(yt.lists.get(0).items));
        assertEquals("Subscriptions · YouTube", yt.lists.get(1).label);
        assertEquals("Trending · YouTube", yt.lists.get(2).label);
        assertEquals("Prime Video", m.app(Apps.PRIME).lists.get(0).label);
        assertNull(m.app(Apps.NINE_NOW));
    }

    @Test
    public void allViewAndAppView() {
        Map<Long, String> channels = Map.of(2L, "Recommended for you", 5L, "Prime Video");
        List<Item> wn = new ArrayList<>();
        for (int i = 0; i < 14; i++) wn.add(wn(Apps.NETFLIX, "N" + i, Item.CONTINUE, 1, 40, i));
        wn.add(wn(Apps.PRIME, "PC", Item.CONTINUE, 1, 40, 100));
        Rules.Model m = build(wn, List.of(pp(Apps.YOUTUBE, 2, "R1", 0), pp(Apps.PRIME, 5, "P1", 0)), channels,
                Set.of(), new HashMap<>(), true, NOW);

        List<Rules.Row> all = Rules.view(m, null);
        assertEquals(3, all.size());
        assertTrue(all.get(0).continueRow);
        assertEquals(12, all.get(0).items.size());
        assertEquals("Recommended for you · YouTube", all.get(1).label);
        assertEquals("Prime Video", all.get(2).label);

        List<Rules.Row> netflix = Rules.view(m, Apps.NETFLIX);
        assertEquals(1, netflix.size());
        assertEquals(15, netflix.get(0).items.size());
        assertEquals(Item.OPEN, netflix.get(0).items.get(14).kind);
        assertEquals("Open Netflix", netflix.get(0).items.get(14).title);

        List<Rules.Row> prime = Rules.view(m, Apps.PRIME);
        assertEquals(Arrays.asList(Rules.CONTINUE_LABEL, "Prime Video"),
                Arrays.asList(prime.get(0).label, prime.get(1).label));
        assertEquals(Item.OPEN, prime.get(0).items.get(prime.get(0).items.size() - 1).kind);
        assertEquals(1, prime.get(1).items.size());

        // An app that's gone from the model falls back to All.
        assertEquals(3, Rules.view(m, Apps.NINE_NOW).size());
    }

    @Test
    public void wording() {
        Item it = wn(Apps.NETFLIX, "Show", Item.CONTINUE, 2, 25, 0);
        it.season = "1";
        it.episode = "3";
        it.episodeTitle = "Pilot";
        assertEquals("S1 · E3 · 23 min left", Rules.subline(it));
        assertEquals("S1 · E3 · Pilot · 23 min left", Rules.heroLine(it));
        it.positionMs = 0;
        it.durationMs = 125 * MIN;
        assertEquals("2 h 5 min left", Rules.timeLeft(it));
        it.positionMs = it.durationMs - 30_000;
        assertEquals("Less than a minute left", Rules.timeLeft(it));
        Item video = pp(Apps.YOUTUBE, 2, "Video", 0);
        video.author = "Channel";
        video.durationMs = 14 * MIN;
        assertEquals("Channel · 14 min", Rules.subline(video));
        Item yt = pp(Apps.YOUTUBE, 2, "Video", 0);
        yt.description = "Some Channel • 2 years ago";
        yt.durationMs = 27 * MIN;
        assertEquals("Some Channel · 27 min", Rules.subline(yt));
        yt.description = "A long synopsis of what happens in this episode, far too long to be a channel name.";
        assertEquals("27 min", Rules.subline(yt));
        assertEquals("59 min", Rules.minutes(59 * MIN));
        assertEquals("1 h", Rules.minutes(60 * MIN));
        assertEquals("Prime Video", Rules.rowLabel("Prime Video", "Prime Video"));
        assertEquals("7plus: Featured Shows", Rules.rowLabel("7plus: Featured Shows", "7plus"));
    }

    @Test
    public void artworkFallsBackInOrder() {
        String max = "https://i.ytimg.com/vi/abc/maxresdefault.jpg";
        assertEquals(List.of(max, "https://i.ytimg.com/vi/abc/hqdefault.jpg", "https://x/b.jpg"),
                Posters.candidates(max, "", null, "https://x/b.jpg", max));
        String signed = "https://i9.ytimg.com/vi_webp/xyz/hq720.webp?sqp=abc&rs=def";
        assertEquals(List.of(signed, "https://i.ytimg.com/vi/xyz/hqdefault.jpg"), Posters.candidates(signed));
        assertEquals(List.of("https://i.ytimg.com/vi/xyz/hqdefault.jpg"),
                Posters.candidates("https://i.ytimg.com/vi/xyz/hqdefault.jpg"));
        assertTrue(Posters.candidates("", null).isEmpty());
    }

    @Test
    public void clockSurvivesSaving() {
        Map<String, long[]> clock = new HashMap<>();
        clock.put("a|b|1|2|", new long[]{5, 7});
        clock.put("c", new long[]{-1, 9});
        Map<String, long[]> back = Store.readClock(Store.writeClock(clock) + "broken line\n");
        assertEquals(2, back.size());
        assertEquals(7, back.get("a|b|1|2|")[1]);
        assertEquals(-1, back.get("c")[0]);
        assertTrue(Store.readClock("").isEmpty());
    }
}
