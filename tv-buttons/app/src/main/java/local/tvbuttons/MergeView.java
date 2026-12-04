package local.tvbuttons;

import android.annotation.SuppressLint;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.os.SystemClock;

/**
 * Merge in the corner panel: arrows slide the tiles (one move a press), OK takes back the last move, a held OK starts
 * a new game. The board is kept while hidden and across restarts; best score in prefs "games" ({@code merge_best}).
 */
@SuppressLint("ViewConstructor") // made in code, never from a layout
final class MergeView extends GameView implements GameOverlay.Recorded {
    private static final float TILE = 50, SPACE = 6;
    private static final long SLIDE_MS = 100, POP_MS = 130, CHEER_MS = 2500;
    static final String STATE = "merge_state", BEST = "merge_best";
    /** Tile colours by value: 2, 4, 8 ... 2048, then gold. */
    private static final int[] FILL = {0xFF3A4A5E, 0xFF2F6F8F, 0xFF1F9E8F, 0xFF2FB36A, 0xFF8BC34A, 0xFFE0B83A,
            0xFFF08A3C, 0xFFEF5B4C, 0xFFE0457B, 0xFFB04FD6, 0xFF6B5BFF, 0xFFFFD24A};
    private static final int DARK_TEXT = 0xFF15181C;

    private final MergeGame game;
    private final Paint cellFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint boardFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tileFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tileText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int best;
    private long animAt, cheerUntil;

    MergeView(GameOverlay host) {
        super(host);
        game = new MergeGame(host.random);
        String saved = prefs().getString(STATE, null);
        if (saved != null) game.load(saved);
        best = prefs().getInt(BEST, 0);
        boardFill.setColor(0x14FFFFFF);
        cellFill.setColor(0x12FFFFFF);
        tileText.setTextAlign(Paint.Align.CENTER);
        tileText.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
    }

    @Override
    String id() {
        return "merge";
    }

    @Override
    float boardWidthDp() {
        return MergeGame.SIZE * TILE + (MergeGame.SIZE + 1) * SPACE;
    }

    @Override
    float boardHeightDp() {
        return boardWidthDp();
    }

    @Override
    public String record() {
        return best > 0 ? "Best " + number(best) : "";
    }

    @Override
    boolean holdsOk() {
        return true;
    }

    @Override
    void arrow(int dir, int repeat) {
        if (repeat > 0) return; // one move a press: a held arrow doesn't sweep the board
        cheerUntil = 0;
        if (!game.move(dir)) {
            invalidate();
            return;
        }
        animAt = SystemClock.uptimeMillis();
        if (game.reachedNow) cheerUntil = animAt + CHEER_MS;
        if (game.score > best) {
            best = game.score;
            prefs().edit().putInt(BEST, best).apply();
        }
        save();
        invalidate();
        if (cheerUntil != 0) postInvalidateDelayed(CHEER_MS);
    }

    /** OK: take back the last move, or after the last move, a new game. */
    @Override
    void ok() {
        if (game.over) newGame();
        else if (game.undo()) save();
        invalidate();
    }

    @Override
    void okLong() {
        newGame();
        invalidate();
    }

    @Override
    boolean inProgress() {
        return game.inProgress();
    }

    @Override
    void restart() {
        newGame();
    }

    private void newGame() {
        game.newGame();
        animAt = 0;
        cheerUntil = 0;
        save();
    }

    private void save() {
        prefs().edit().putString(STATE, game.save()).apply();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        String hint = game.over ? "OK: new game   ·   " + host.backHint()
                : "OK undo · Hold OK new game · " + host.backHint();
        drawPanel(canvas, "MERGE", number(game.score) + "   ·   BEST " + number(Math.max(best, game.score)),
                0xF2FFFFFF, hint);
        float left = boardLeft(), top = boardTop(), u = d;
        r.set(left, top, left + boardWidthDp() * u, top + boardHeightDp() * u);
        canvas.drawRoundRect(r, 12 * u, 12 * u, boardFill);
        for (int c = 0; c < MergeGame.CELLS; c++) {
            r.set(x(c), y(c), x(c) + TILE * u, y(c) + TILE * u);
            canvas.drawRoundRect(r, 8 * u, 8 * u, cellFill);
        }

        long t = animAt == 0 ? Long.MAX_VALUE : SystemClock.uptimeMillis() - animAt;
        if (t < SLIDE_MS && !game.slides.isEmpty()) {
            float k = (float) t / SLIDE_MS;
            k = 1 - (1 - k) * (1 - k); // ease out
            for (int[] s : game.slides) {
                float x = x(s[0]) + (x(s[1]) - x(s[0])) * k, y = y(s[0]) + (y(s[1]) - y(s[0])) * k;
                drawTile(canvas, s[2], x, y, 1f);
            }
            postInvalidateOnAnimation();
        } else {
            float k = t == Long.MAX_VALUE ? 1f : Math.min(1f, (float) (t - SLIDE_MS) / POP_MS);
            for (int c = 0; c < MergeGame.CELLS; c++) {
                int v = game.tiles[c];
                if (v == 0) continue;
                float scale = 1f;
                if (k < 1f && c == game.spawned) scale = 0.35f + 0.65f * k;
                else if (k < 1f && game.joined[c]) scale = 1f + 0.12f * (float) Math.sin(Math.PI * k);
                drawTile(canvas, v, x(c), y(c), scale);
            }
            if (k < 1f) postInvalidateOnAnimation();
        }

        if (game.over) {
            drawBox(canvas, "NO MOVES LEFT", "Score " + number(game.score) + (game.score >= best && best > 0
                    ? "   ·   new best!" : "   ·   Best " + number(best)));
        } else if (cheerUntil != 0 && SystemClock.uptimeMillis() < cheerUntil) {
            drawBox(canvas, number(MergeGame.GOAL) + "!", "Made it. Keep going?");
        }
    }

    private float x(int c) {
        return boardLeft() + (SPACE + (c % MergeGame.SIZE) * (TILE + SPACE)) * d;
    }

    private float y(int c) {
        return boardTop() + (SPACE + (c / MergeGame.SIZE) * (TILE + SPACE)) * d;
    }

    private void drawTile(Canvas canvas, int value, float x, float y, float scale) {
        int level = Integer.numberOfTrailingZeros(value) - 1; // 2 → 0
        int fill = FILL[Math.max(0, Math.min(FILL.length - 1, level))];
        tileFill.setColor(fill);
        float size = TILE * d * scale, cx = x + TILE * d / 2, cy = y + TILE * d / 2;
        r.set(cx - size / 2, cy - size / 2, cx + size / 2, cy + size / 2);
        canvas.drawRoundRect(r, 8 * d * scale, 8 * d * scale, tileFill);
        String text = Integer.toString(value);
        float textSize = text.length() <= 2 ? 22 : text.length() == 3 ? 19 : text.length() == 4 ? 15.5f : 12.5f;
        tileText.setTextSize(textSize * d * scale);
        boolean dark = fill == 0xFF8BC34A || fill == 0xFFE0B83A || fill == 0xFFFFD24A;
        tileText.setColor(dark ? DARK_TEXT : 0xFFFFFFFF);
        canvas.drawText(text, cx, cy + tileText.getTextSize() * 0.36f, tileText);
    }
}
