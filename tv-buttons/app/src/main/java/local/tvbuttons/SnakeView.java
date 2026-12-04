package local.tvbuttons;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.DisplayMetrics;
import android.util.Log;

/**
 * Snake over the whole screen, see-through: arrows steer, OK pauses, the opening button closes, Back closes (or goes
 * back to the picker). Hitting the edge or the snake's own body ends the game; a new one starts 3 seconds later.
 * Nothing is redrawn while the snake waits for an arrow or is paused. Every opening starts a new game. The best score
 * is kept (prefs "snake", since 2.4).
 */
@SuppressLint("ViewConstructor") // made in code, never from a layout
final class SnakeView extends GameView implements GameOverlay.Recorded {
    private static final String TAG = "TvButtons";
    static final String PREFS = "snake";
    static final String PREF_BEST = "best";
    /** Grid cell size: 26 dp gives a 36 x 20 field on a 1920 x 1080 TV. */
    private static final float CELL_DP = 26f;
    private static final long GAME_OVER_MS = 3000, COUNTDOWN_STEP_MS = 1000;

    private final SharedPreferences snakePrefs;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final int cell;
    private SnakeGame game;
    private boolean paused, newBest;
    private int best;
    /** Uptime of the death; 0 while alive. */
    private long diedAt;
    private final Runnable step = this::step;

    private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bodyFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bodyLine = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint headFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint eye = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fruitFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fruitGlow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint goldFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint goldRing = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shine = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint big = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint small = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint chipText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int fieldLeft, fieldTop;

    SnakeView(GameOverlay host) {
        super(host);
        snakePrefs = host.context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        cell = Math.round(CELL_DP * d);
        edge.setStyle(Paint.Style.STROKE);
        edge.setStrokeWidth(2 * d);
        edge.setColor(0x40FFFFFF);
        glow.setColor(0x3334E07A);
        bodyFill.setColor(0xE634E07A);
        bodyLine.setStyle(Paint.Style.STROKE);
        bodyLine.setStrokeWidth(1.5f * d);
        bodyLine.setColor(0xCC0A2E1A);
        headFill.setColor(0xFF8CFFC0);
        eye.setColor(0xFF0B1A12);
        fruitFill.setColor(0xFFFF4757);
        fruitGlow.setColor(0x40FF4757);
        goldFill.setColor(0xFFFFD24A);
        goldRing.setStyle(Paint.Style.STROKE);
        goldRing.setStrokeWidth(2 * d);
        goldRing.setStrokeCap(Paint.Cap.ROUND);
        goldRing.setColor(0xCCFFD24A);
        shine.setColor(0x66FFFFFF);
        panel.setColor(0xD90B0D10);
        big.setColor(0xFFFFFFFF);
        big.setTextAlign(Paint.Align.CENTER);
        big.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        big.setTextSize(44 * d);
        big.setLetterSpacing(0.08f);
        small.setColor(0xD9FFFFFF);
        small.setTextAlign(Paint.Align.CENTER);
        small.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        small.setTextSize(15 * d);
        chipText.setColor(0xE6FFFFFF);
        chipText.setTextAlign(Paint.Align.RIGHT);
        chipText.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        chipText.setTextSize(14 * d);
        chipText.setLetterSpacing(0.06f);
    }

    @Override
    String id() {
        return "snake";
    }

    @Override
    boolean fullScreen() {
        return true;
    }

    @Override
    float boardWidthDp() {
        return 0;
    }

    @Override
    float boardHeightDp() {
        return 0;
    }

    @Override
    public String record() {
        int b = snakePrefs.getInt(PREF_BEST, 0);
        return b > 0 ? "Best " + b : "";
    }

    @Override
    void shown() {
        DisplayMetrics dm = getResources().getDisplayMetrics();
        best = snakePrefs.getInt(PREF_BEST, 0);
        game = new SnakeGame(dm.widthPixels / cell, dm.heightPixels / cell, host.random);
        paused = false;
        newBest = false;
        diedAt = 0;
        Log.i(TAG, "snake: " + game.cols + " x " + game.rows);
        invalidate();
    }

    @Override
    void hidden() {
        main.removeCallbacks(step);
        game = null;
    }

    @Override
    void arrow(int dir, int repeat) {
        if (game == null || diedAt != 0) return;
        boolean wasWaiting = !game.started;
        if (paused) {
            paused = false;
            wasWaiting = true;
        }
        game.turn(dir);
        if (wasWaiting) schedule(0);
        invalidate();
    }

    @Override
    void ok() {
        togglePause();
    }

    private void togglePause() {
        if (game == null || diedAt != 0 || !game.started) return;
        paused = !paused;
        if (paused) main.removeCallbacks(step);
        else schedule(0);
        invalidate();
    }

    /** TCL's quick settings or a dialog took the keys: pause, so the snake doesn't run on unseen. */
    @Override
    void focusLost() {
        if (game != null && game.started && diedAt == 0 && !paused) togglePause();
    }

    private void schedule(long delay) {
        main.removeCallbacks(step);
        main.postDelayed(step, delay);
    }

    private void step() {
        if (game == null) return;
        long now = SystemClock.uptimeMillis();
        if (diedAt != 0) {
            if (now - diedAt >= GAME_OVER_MS) {
                diedAt = 0;
                newBest = false;
                game.reset();
                game.start(); // the new game runs straight away
                schedule(game.intervalMs());
            } else {
                schedule(Math.min(COUNTDOWN_STEP_MS, GAME_OVER_MS - (now - diedAt)));
            }
            invalidate();
            return;
        }
        if (paused || !game.started) return;
        SnakeGame.Event ev = game.tick();
        if (ev == SnakeGame.Event.DIED) {
            diedAt = now;
            if (game.score > best) {
                best = game.score;
                newBest = true;
                snakePrefs.edit().putInt(PREF_BEST, best).apply();
            }
            schedule(COUNTDOWN_STEP_MS);
        } else {
            schedule(game.intervalMs());
        }
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        SnakeGame g = game;
        if (g == null) return;
        fieldLeft = (getWidth() - g.cols * cell) / 2;
        fieldTop = (getHeight() - g.rows * cell) / 2;
        float inset = 1 * d;
        r.set(fieldLeft - inset, fieldTop - inset, fieldLeft + g.cols * cell + inset, fieldTop + g.rows * cell + inset);
        canvas.drawRoundRect(r, 10 * d, 10 * d, edge);

        if (g.fruit >= 0) drawFruit(canvas, g, g.fruit, fruitFill, fruitGlow);
        if (g.gold >= 0) {
            drawFruit(canvas, g, g.gold, goldFill, null);
            float cx = cx(g, g.gold), cy = cy(g, g.gold), rad = cell * 0.48f;
            r.set(cx - rad, cy - rad, cx + rad, cy + rad);
            canvas.drawArc(r, -90, 360f * g.goldTicks / SnakeGame.GOLD_TICKS, false, goldRing);
        }

        float pad = cell * 0.1f, round = cell * 0.3f;
        boolean first = true;
        for (int c : g.body) {
            float left = fieldLeft + g.x(c) * cell, top = fieldTop + g.y(c) * cell;
            r.set(left - pad, top - pad, left + cell + pad, top + cell + pad);
            canvas.drawRoundRect(r, round * 1.4f, round * 1.4f, glow);
            r.set(left + pad, top + pad, left + cell - pad, top + cell - pad);
            canvas.drawRoundRect(r, round, round, first ? headFill : bodyFill);
            canvas.drawRoundRect(r, round, round, bodyLine);
            if (first) drawEyes(canvas, g, left, top);
            first = false;
        }

        drawScore(canvas, g);
        if (diedAt != 0) {
            long left = Math.max(1, (GAME_OVER_MS - (SystemClock.uptimeMillis() - diedAt) + 999) / 1000);
            String line = newBest ? "New best: " + g.score + "!" : "Score " + g.score + "   ·   Best " + best;
            drawMessage(canvas, "GAME OVER", line, "Restarting in " + left + "…");
        } else if (paused) {
            drawMessage(canvas, "PAUSED", "An arrow or OK carries on", null);
        } else if (!g.started) {
            drawHint(canvas, "Press an arrow to start   ·   OK pauses   ·   " + host.backHint());
        }
    }

    private float cx(SnakeGame g, int c) {
        return fieldLeft + g.x(c) * cell + cell / 2f;
    }

    private float cy(SnakeGame g, int c) {
        return fieldTop + g.y(c) * cell + cell / 2f;
    }

    private void drawFruit(Canvas canvas, SnakeGame g, int c, Paint fill, Paint halo) {
        float x = cx(g, c), y = cy(g, c), rad = cell * 0.34f;
        if (halo != null) canvas.drawCircle(x, y, rad * 1.6f, halo);
        canvas.drawCircle(x, y, rad, fill);
        canvas.drawCircle(x - rad * 0.35f, y - rad * 0.35f, rad * 0.28f, shine);
    }

    private void drawEyes(Canvas canvas, SnakeGame g, float left, float top) {
        float c = cell / 2f, off = cell * 0.2f, fwd = cell * 0.16f, rad = cell * 0.08f;
        float ex = 0, ey = 0, sx = 0, sy = 0;
        switch (g.direction) {
            case SnakeGame.UP: ey = -fwd; sx = off; break;
            case SnakeGame.DOWN: ey = fwd; sx = off; break;
            case SnakeGame.LEFT: ex = -fwd; sy = off; break;
            default: ex = fwd; sy = off; break;
        }
        canvas.drawCircle(left + c + ex + sx, top + c + ey + sy, rad, eye);
        canvas.drawCircle(left + c + ex - sx, top + c + ey - sy, rad, eye);
    }

    private void drawScore(Canvas canvas, SnakeGame g) {
        String text = g.score + "   ·   BEST " + Math.max(best, g.score);
        float w = chipText.measureText(text), right = getWidth() - 28 * d, top = 22 * d, h = 30 * d;
        r.set(right - w - 28 * d, top, right, top + h);
        canvas.drawRoundRect(r, h / 2, h / 2, panel);
        canvas.drawText(text, right - 14 * d, top + h / 2 + chipText.getTextSize() * 0.36f, chipText);
    }

    private void drawMessage(Canvas canvas, String title, String line, String sub) {
        float w = 460 * d, h = (sub != null ? 150 : 118) * d, cx = getWidth() / 2f, cy = getHeight() / 2f;
        r.set(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2);
        canvas.drawRoundRect(r, 22 * d, 22 * d, panel);
        float y = r.top + 58 * d;
        canvas.drawText(title, cx, y, big);
        canvas.drawText(line, cx, y + 34 * d, small);
        if (sub != null) canvas.drawText(sub, cx, y + 62 * d, small);
    }

    private void drawHint(Canvas canvas, String text) {
        float w = small.measureText(text) + 40 * d, h = 40 * d, cx = getWidth() / 2f, bottom = getHeight() - 48 * d;
        r.set(cx - w / 2, bottom - h, cx + w / 2, bottom);
        canvas.drawRoundRect(r, h / 2, h / 2, panel);
        canvas.drawText(text, cx, bottom - h / 2 + small.getTextSize() * 0.36f, small);
    }
}
