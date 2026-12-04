package local.tvbuttons;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;

/**
 * Button → action mappings. The built-in list is {@code R.array.mappings} (strings.xml). A file pushed to the TV,
 * {@code /sdcard/Android/data/local.tvbuttons/files/mappings.txt}, REPLACES it when present, so another TV with other
 * HDMI ports, buttons or cameras needs no rebuild. Same format as strings.xml, one {@code <keyCode>=<target>} per line;
 * '#' starts a comment. The service re-reads the file when it changes (checked on each button press). On top of
 * either, the four colour buttons can be set on the setup screen (prefs "buttons"), which wins for those buttons.
 */
final class Mappings {
    private static final String TAG = "TvButtons";
    static final String FILE_NAME = "mappings.txt";
    /** The four colour buttons, in the remote's order. Their jobs can be set on the setup screen (prefs "buttons"). */
    static final String[] COLOUR_KEYS = {"KEYCODE_PROG_RED", "KEYCODE_PROG_GREEN", "KEYCODE_PROG_YELLOW",
            "KEYCODE_PROG_BLUE"};
    static final String BUTTON_PREFS = "buttons";
    /** The games switched on or off on the setup screen (prefs "buttons"); on by default. */
    static final String PREF_GAMES_ON = "games_on";
    /** 2.4's Snake switch: the starting value of the games switch. */
    private static final String PREF_SNAKE_ON = "snake_on";
    /** The game picker's target; a game's own is "game:<id>" ("snake" is 2.4's name for game:snake). */
    static final String GAMES = "games";
    /** Every game, in the picker's order. */
    static final String[] GAME_IDS = {"snake", "merge", "mines", "pairs", "colours"};

    private Mappings() {
    }

    static File file(Context context) {
        File dir = context.getExternalFilesDir(null);
        return dir == null ? null : new File(dir, FILE_NAME);
    }

    /** The file's stamp (0 when absent), to notice a pushed or deleted file. */
    static long stamp(Context context) {
        File f = file(context);
        return f != null && f.isFile() ? f.lastModified() ^ f.length() : 0;
    }

    /**
     * The mappings in force: the pushed file when present, else the built-in list (file order kept), with the colour
     * buttons set on the setup screen on top.
     */
    static Map<String, String> load(Context context) {
        Map<String, String> m = withColours(base(context), colours(context));
        Log.i(TAG, "mappings: " + m.size() + (fromFile(context) ? " from " + FILE_NAME : " built in")
                + ", colour buttons from the setup screen applied");
        return m;
    }

    /** The pushed file when present, else the built-in list; without the setup screen's colour buttons. */
    static Map<String, String> base(Context context) {
        File f = file(context);
        if (f != null && f.isFile()) {
            List<String> lines = new ArrayList<>();
            try (BufferedReader r = new BufferedReader(
                    new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8))) {
                for (String line; (line = r.readLine()) != null; ) lines.add(line);
                return parse(lines);
            } catch (Exception e) {
                Log.w(TAG, "could not read " + FILE_NAME + ", using the built-in mappings: " + e);
            }
        }
        List<String> builtIn = new ArrayList<>();
        Collections.addAll(builtIn, context.getResources().getStringArray(R.array.mappings));
        return parse(builtIn);
    }

    /** The colour buttons set on the setup screen: key to target, "" for "does nothing". Unset buttons are absent. */
    static Map<String, String> colours(Context context) {
        SharedPreferences p = context.getSharedPreferences(BUTTON_PREFS, Context.MODE_PRIVATE);
        Map<String, String> out = new LinkedHashMap<>();
        for (String key : COLOUR_KEYS) if (p.contains(key)) out.put(key, p.getString(key, ""));
        return out;
    }

    /** The base mappings with the colour buttons laid over them; "" removes a button. Plain Java (unit-tested). */
    static Map<String, String> withColours(Map<String, String> base, Map<String, String> colours) {
        Map<String, String> m = new LinkedHashMap<>(base);
        for (Map.Entry<String, String> e : colours.entrySet()) {
            String target = e.getValue() == null ? "" : e.getValue().trim();
            if (target.isEmpty()) m.remove(e.getKey());
            else m.put(e.getKey(), target);
        }
        return Collections.unmodifiableMap(m);
    }

    static boolean gamesOn(Context context) {
        SharedPreferences p = context.getSharedPreferences(BUTTON_PREFS, Context.MODE_PRIVATE);
        return p.contains(PREF_GAMES_ON) ? p.getBoolean(PREF_GAMES_ON, true) : p.getBoolean(PREF_SNAKE_ON, true);
    }

    /** The game picker or a game. */
    static boolean isGameTarget(String target) {
        return target != null && (target.equals(GAMES) || target.equals("snake") || target.startsWith("game:"));
    }

    /** The game a target opens ("snake", "merge"...); null for the picker or another target. */
    static String gameId(String target) {
        if (target == null) return null;
        if (target.equals("snake")) return "snake";
        return target.startsWith("game:") ? target.substring(5) : null;
    }

    /** One spelling per job: 2.4's "snake" is game:snake. */
    static String normalise(String target) {
        return "snake".equals(target) ? "game:snake" : target;
    }

    /** 0..3 for the red, green, yellow and blue buttons; -1 for any other key. */
    static int colourIndex(String key) {
        for (int i = 0; i < COLOUR_KEYS.length; i++) if (COLOUR_KEYS[i].equals(key)) return i;
        return -1;
    }

    static boolean fromFile(Context context) {
        File f = file(context);
        return f != null && f.isFile();
    }

    private static Map<String, String> parse(List<String> lines) {
        Map<String, String> m = new LinkedHashMap<>();
        for (String raw : lines) {
            int hash = raw.indexOf('#');
            String line = (hash >= 0 ? raw.substring(0, hash) : raw).trim();
            int eq = line.indexOf('=');
            if (eq > 0 && eq < line.length() - 1) m.put(line.substring(0, eq).trim(), line.substring(eq + 1).trim());
        }
        return Collections.unmodifiableMap(m);
    }

    /** The recorder channels of a {@code camera:<n>} or {@code camera:<n>,<n>,...} target; null for other targets. */
    static int[] cameraChannels(String target) {
        if (target == null || !target.startsWith("camera:")) return null;
        String[] parts = target.substring(7).split(",");
        List<Integer> out = new ArrayList<>();
        for (String p : parts) {
            try {
                int n = Integer.parseInt(p.trim());
                if (n > 0 && !out.contains(n)) out.add(n);
            } catch (NumberFormatException ignored) {
            }
        }
        if (out.isEmpty()) return null;
        int[] a = new int[out.size()];
        for (int i = 0; i < a.length; i++) a[i] = out.get(i);
        return a;
    }

    /** Every recorder channel any button shows, in order, for the setup screen. */
    static List<Integer> allCameras(Map<String, String> mappings) {
        TreeSet<Integer> set = new TreeSet<>();
        for (String target : mappings.values()) {
            int[] ch = cameraChannels(target);
            if (ch != null) for (int n : ch) set.add(n);
        }
        return new ArrayList<>(set);
    }

    /** The first channel of every camera button, in mapping order: what "Keep cameras ready" keeps running. */
    static List<Integer> firstCameras(Map<String, String> mappings) {
        List<Integer> out = new ArrayList<>();
        for (String target : mappings.values()) {
            int[] ch = cameraChannels(target);
            if (ch != null && !out.contains(ch[0])) out.add(ch[0]);
        }
        return out;
    }

    /** The first button that shows channel n, by its spoken name, for hints ("yellow"); null when none does. */
    static String buttonForCamera(Map<String, String> mappings, int n) {
        for (Map.Entry<String, String> e : mappings.entrySet()) {
            int[] ch = cameraChannels(e.getValue());
            if (ch != null) for (int c : ch) if (c == n) return buttonName(e.getKey());
        }
        return null;
    }

    /** A key's name as people say it: KEYCODE_PROG_YELLOW → "yellow", 4141 → "button 4141". */
    static String buttonName(String key) {
        if (key.startsWith("KEYCODE_PROG_")) return key.substring(13).toLowerCase(Locale.ROOT);
        if (key.startsWith("KEYCODE_")) return key.substring(8).toLowerCase(Locale.ROOT).replace('_', ' ');
        return "button " + key;
    }
}
