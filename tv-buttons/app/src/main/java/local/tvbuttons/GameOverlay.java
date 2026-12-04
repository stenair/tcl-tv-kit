package local.tvbuttons;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.PixelFormat;
import android.os.SystemClock;
import android.util.Log;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.WindowManager;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * The games window: the picker (a small see-through menu, bottom-left) and the games. A button mapped to
 * {@code games} opens the picker; one mapped to {@code game:<id>} opens that game straight away. While it shows, the
 * window takes the arrows, OK and Back (the app underneath keeps playing; volume, play/pause, Home and other mapped
 * buttons work as always). The opening button closes it at once; Back steps back (game → picker → closed). Home,
 * standby and a button that opens something else close it too.
 *
 * <p>Games keep their place while hidden and across restarts (prefs "games": {@code <id>_state}; holding OK on a
 * game in the picker starts it afresh), except Snake,
 * which starts afresh. Best scores: prefs "games" ({@code <id>_best}...), and Snake's in prefs "snake" (since 2.4).
 */
final class GameOverlay {
    private static final String TAG = "TvButtons";
    static final String PREFS = "games";
    private static final String PREF_LAST = "last";
    /** A press of the opening button closer than this after a close by that button is the same press, seen twice. */
    private static final long SAME_PRESS_MS = 800;

    final Context context;
    final SharedPreferences prefs;
    final Random random = new Random();
    private final WindowManager windows;
    private final Map<String, GameView> games = new HashMap<>();
    private PickerView picker;
    private GameView current;
    /** The button that opened the window: it closes it again. */
    private int openedBy = KeyEvent.KEYCODE_UNKNOWN;
    private boolean fromPicker;
    private int closedKey = KeyEvent.KEYCODE_UNKNOWN;
    private long closedByKeyAt;

    GameOverlay(Context serviceContext) {
        context = serviceContext;
        windows = serviceContext.getSystemService(WindowManager.class);
        prefs = serviceContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    boolean showing() {
        return current != null;
    }

    /** Colour copy is showing: the colour buttons play it. */
    boolean takesColourKeys() {
        return current != null && current.takesColourKeys();
    }

    void colourKey(int colour) {
        if (current != null) current.colourKey(colour);
    }

    /**
     * A mapped button: {@code key} as mapped (KEYCODE_PROG_GREEN, 4141...), {@code target} "games", "game:<id>" or
     * "snake". The button that opened the window closes it; another games button switches to its own screen.
     */
    void press(String key, String target) {
        int code = KeyEvent.keyCodeFromString(key);
        if (code == KeyEvent.KEYCODE_UNKNOWN) code = KeyEvent.KEYCODE_PROG_GREEN;
        if (showing() && code == openedBy) {
            close();
            return;
        }
        if (!showing() && code == closedKey && SystemClock.uptimeMillis() - closedByKeyAt < SAME_PRESS_MS) {
            return; // the window already closed on this press
        }
        openedBy = code;
        String id = Mappings.gameId(target);
        if (id == null) openPicker(null);
        else openGame(id, false);
    }

    void openPicker(String select) {
        if (picker == null) picker = new PickerView(this);
        picker.select(select != null ? select : prefs.getString(PREF_LAST, Mappings.GAME_IDS[0]));
        fromPicker = false;
        show(picker);
    }

    void openGame(String id, boolean chosenInPicker) {
        openGame(id, chosenInPicker, false);
    }

    /** {@code fresh}: the kept game is dropped first (hold OK in the picker). */
    void openGame(String id, boolean chosenInPicker, boolean fresh) {
        GameView game = game(id);
        if (game == null) {
            Log.w(TAG, "games: no game called " + id);
            return;
        }
        if (fresh && game != current) {
            game.restart();
            Log.i(TAG, "games: new " + id);
        }
        fromPicker = chosenInPicker;
        prefs.edit().putString(PREF_LAST, id).apply();
        show(game);
    }

    /** Back: from a game chosen in the picker, the picker; otherwise closed. */
    void back() {
        if (current != null && current != picker && fromPicker) openPicker(current.id());
        else close();
    }

    /** What Back does, for the hints. */
    String backHint() {
        return fromPicker ? "Back: games" : "Back closes";
    }

    /** Closes at once; safe to call when closed. */
    void close() {
        GameView v = current;
        if (v == null) return;
        current = null;
        v.hidden();
        remove(v);
        Log.i(TAG, "games: closed");
    }

    /** The window's keys, before the screen's own. */
    boolean onKey(GameView v, KeyEvent e) {
        if (v != current) return false;
        int code = e.getKeyCode();
        boolean down = e.getAction() == KeyEvent.ACTION_DOWN;
        if (v.takesColourKeys() && isColourKey(code)) return true; // played from the service, which sees every press
        if (code == openedBy) {
            if (down && e.getRepeatCount() == 0) {
                closedKey = code;
                closedByKeyAt = SystemClock.uptimeMillis();
                close();
            }
            return true;
        }
        if (code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_ESCAPE) {
            if (down) {
                if (e.getRepeatCount() == 0) v.backDown = true;
            } else if (v.backDown) {
                v.backDown = false;
                back();
            }
            return true;
        }
        return v.handleKey(e);
    }

    /** A best score or record for the picker ("Best 23"); "" when none yet. */
    String record(String id) {
        GameView g = game(id);
        return g instanceof Recorded ? ((Recorded) g).record() : "";
    }

    /** A game's own New game button started it afresh. */
    void newGame(GameView v) {
        Log.i(TAG, "games: new " + v.id());
    }

    /** A game of {@code id} is under way, kept for next time. */
    boolean inProgress(String id) {
        GameView g = game(id);
        return g != null && g.inProgress();
    }

    /** A game screen that has a record to show in the picker. */
    interface Recorded {
        String record();
    }

    String name(String id) {
        return name(context, id);
    }

    static String name(Context c, String id) {
        switch (id) {
            case "snake": return c.getString(R.string.game_snake);
            case "merge": return c.getString(R.string.game_merge);
            case "mines": return c.getString(R.string.game_mines);
            case "pairs": return c.getString(R.string.game_pairs);
            case "colours": return c.getString(R.string.game_colours);
            default: return id;
        }
    }

    /** Every game's record for the setup screen ("Snake 23 · Merge 1,204 · Mines won 2 of 5..."); "" when none. */
    static String records(Context c) {
        SharedPreferences g = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        List<String> out = new ArrayList<>();
        int snake = c.getSharedPreferences(SnakeView.PREFS, Context.MODE_PRIVATE).getInt(SnakeView.PREF_BEST, 0);
        if (snake > 0) out.add(name(c, "snake") + " " + snake);
        int merge = g.getInt(MergeView.BEST, 0);
        if (merge > 0) out.add(name(c, "merge") + " " + GameView.number(merge));
        int played = g.getInt(MinesView.PLAYED, 0);
        if (played > 0) out.add(name(c, "mines") + " won " + g.getInt(MinesView.WON, 0) + " of " + played);
        int pairs = g.getInt(PairsView.BEST, 0);
        if (pairs > 0) out.add(name(c, "pairs") + " " + pairs + " tries");
        int colours = g.getInt(ColourCopyView.BEST, 0);
        if (colours > 0) out.add(name(c, "colours") + " " + colours);
        return String.join("   ·   ", out);
    }

    private GameView game(String id) {
        GameView g = games.get(id);
        if (g != null) return g;
        switch (id) {
            case "snake": g = new SnakeView(this); break;
            case "merge": g = new MergeView(this); break;
            case "mines": g = new MinesView(this); break;
            case "pairs": g = new PairsView(this); break;
            case "colours": g = new ColourCopyView(this); break;
            default: return null;
        }
        games.put(id, g);
        return g;
    }

    private static boolean isColourKey(int code) {
        return code == KeyEvent.KEYCODE_PROG_RED || code == KeyEvent.KEYCODE_PROG_GREEN
                || code == KeyEvent.KEYCODE_PROG_YELLOW || code == KeyEvent.KEYCODE_PROG_BLUE;
    }

    /** Puts {@code v} up in place of what shows: the new window first, then the old one goes, so focus never drops. */
    private void show(GameView v) {
        GameView old = current;
        if (old == v) return;
        float d = context.getResources().getDisplayMetrics().density;
        WindowManager.LayoutParams lp;
        int flags = WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED;
        // Focusable on purpose: the arrows must reach the game, not the app underneath.
        if (v.fullScreen()) {
            lp = new WindowManager.LayoutParams(WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    flags, PixelFormat.TRANSLUCENT);
            lp.gravity = Gravity.TOP | Gravity.START;
        } else {
            lp = new WindowManager.LayoutParams(Math.round(v.widthDp() * d), Math.round(v.heightDp() * d),
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, flags, PixelFormat.TRANSLUCENT);
            lp.gravity = Gravity.BOTTOM | Gravity.START;
            lp.x = Math.round(40 * d);
            lp.y = Math.round(40 * d);
        }
        lp.windowAnimations = 0; // instant
        lp.setTitle("TV Buttons games");
        v.resetKeys();
        try {
            windows.addView(v, lp);
        } catch (RuntimeException e) {
            Log.w(TAG, "games: could not open " + v.id() + ": " + e);
            return;
        }
        current = v;
        v.requestFocus();
        v.shown();
        Log.i(TAG, "games: " + v.id());
        if (old != null) {
            old.hidden();
            remove(old);
        }
    }

    private void remove(GameView v) {
        try {
            windows.removeViewImmediate(v);
        } catch (RuntimeException ignored) {
            // already gone with its window
        }
    }
}
