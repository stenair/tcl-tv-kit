package local.tvbuttons;

import android.annotation.SuppressLint;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

/**
 * Pairs in the corner panel: 16 cards, 8 pictures twice. Arrows move, OK turns a card. A miss turns back over after a
 * moment (or at the next card). The board is kept while hidden and across restarts; fewest tries in prefs "games"
 * ({@code pairs_best}).
 */
@SuppressLint("ViewConstructor") // made in code, never from a layout
final class PairsView extends GameView implements GameOverlay.Recorded {
    private static final float CARD_W = 48, CARD_H = 56, SPACE = 8;
    private static final long MISS_MS = 1100, FLIP_MS = 130;
    static final String STATE = "pairs_state", BEST = "pairs_best";
    /** Picture colours: circle, square, triangle, diamond, star, heart, ring, plus. */
    private static final int[] COLOUR = {0xFFFF5C5C, 0xFF4DA3FF, 0xFF4CD97B, 0xFFFFD24A, 0xFFB98CFF, 0xFFFF7EB6,
            0xFFFF9F43, 0xFF3FD5C9};

    private final PairsGame game;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Paint back = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint backMark = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint face = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint picture = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint cursor = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final long[] flippedAt = new long[PairsGame.CARDS];
    private final Runnable hideMiss = () -> {
        if (gameHideMiss()) invalidate();
    };
    private int at, best;
    private boolean newBest;

    PairsView(GameOverlay host) {
        super(host);
        game = new PairsGame(host.random);
        String saved = prefs().getString(STATE, null);
        if (saved != null) game.load(saved);
        best = prefs().getInt(BEST, 0);
        back.setColor(0x38FFFFFF);
        backMark.setColor(0x24FFFFFF);
        face.setColor(0xF21E232B);
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeWidth(4 * d);
        cursor.setStyle(Paint.Style.STROKE);
        cursor.setStrokeWidth(2 * d);
        cursor.setColor(0xF2FFFFFF);
    }

    private boolean gameHideMiss() {
        return game.hideMiss();
    }

    @Override
    String id() {
        return "pairs";
    }

    @Override
    float boardWidthDp() {
        return PairsGame.COLS * CARD_W + (PairsGame.COLS + 1) * SPACE;
    }

    @Override
    float boardHeightDp() {
        return PairsGame.ROWS * CARD_H + (PairsGame.ROWS + 1) * SPACE;
    }

    @Override
    public String record() {
        return best > 0 ? "Best " + best + " tries" : "";
    }

    @Override
    void hidden() {
        main.removeCallbacks(hideMiss);
        game.hideMiss();
    }

    @Override
    boolean inProgress() {
        return game.inProgress();
    }

    @Override
    void restart() {
        main.removeCallbacks(hideMiss);
        game.newGame();
        newBest = false;
        at = 0;
        save();
        invalidate();
    }

    @Override
    boolean hasNewButton() {
        return true;
    }

    @Override
    void arrow(int dir, int repeat) {
        int x = at % PairsGame.COLS, y = at / PairsGame.COLS;
        if (dir == DOWN && y == PairsGame.ROWS - 1) {
            if (repeat == 0) enterButton(); // a held Down stops at the bottom row
            return;
        }
        if (dir == UP) y = Math.max(0, y - 1);
        else if (dir == DOWN) y = Math.min(PairsGame.ROWS - 1, y + 1);
        else if (dir == LEFT) x = Math.max(0, x - 1);
        else x = Math.min(PairsGame.COLS - 1, x + 1);
        at = y * PairsGame.COLS + x;
        invalidate();
    }

    @Override
    void ok() {
        if (game.done) {
            game.newGame();
            newBest = false;
            save();
            invalidate();
            return;
        }
        main.removeCallbacks(hideMiss);
        PairsGame.Result result = game.turn(at);
        if (result == PairsGame.Result.NOTHING) {
            invalidate();
            return;
        }
        flippedAt[at] = SystemClock.uptimeMillis();
        if (result == PairsGame.Result.MISS) main.postDelayed(hideMiss, MISS_MS);
        if (result == PairsGame.Result.DONE && (best == 0 || game.moves < best)) {
            best = game.moves;
            newBest = true;
            prefs().edit().putInt(BEST, best).apply();
        }
        save();
        invalidate();
    }

    private void save() {
        prefs().edit().putString(STATE, game.save()).apply();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        String score = game.moves == 1 ? "1 try" : game.moves + " tries";
        if (best > 0) score += "   ·   BEST " + best;
        String hint = game.done ? "OK: new game   ·   " + host.backHint()
                : "OK turns a card   ·   " + host.backHint();
        drawPanel(canvas, "PAIRS", score, 0xF2FFFFFF, hint);

        long now = SystemClock.uptimeMillis();
        boolean animating = false;
        float u = d, w = CARD_W * u, h = CARD_H * u, round = 8 * u;
        for (int c = 0; c < PairsGame.CARDS; c++) {
            float x = x(c), y = y(c), cx = x + w / 2, cy = y + h / 2;
            if (!game.faceUp(c)) {
                r.set(x, y, x + w, y + h);
                canvas.drawRoundRect(r, round, round, back);
                drawDiamond(canvas, cx, cy, 6 * u, backMark);
                continue;
            }
            long t = now - flippedAt[c];
            float scale = t < FLIP_MS ? 0.15f + 0.85f * t / FLIP_MS : 1f;
            if (t < FLIP_MS) animating = true;
            int save = canvas.save();
            canvas.scale(scale, 1f, cx, cy);
            boolean dim = game.matched[c];
            face.setAlpha(dim ? 0x59 : 0xF2);
            r.set(x, y, x + w, y + h);
            canvas.drawRoundRect(r, round, round, face);
            drawPicture(canvas, game.card[c], cx, cy, dim);
            canvas.restoreToCount(save);
        }
        if (!onButton()) {
            float x = x(at), y = y(at), out = 2 * u;
            r.set(x - out, y - out, x + w + out, y + h + out);
            canvas.drawRoundRect(r, round + out, round + out, cursor);
        }
        if (animating) postInvalidateOnAnimation();

        if (game.done) {
            drawBox(canvas, "ALL PAIRS", game.moves + " tries" + (newBest ? "   ·   new best!" : "   ·   Best " + best));
        }
    }

    private float x(int c) {
        return boardLeft() + (SPACE + (c % PairsGame.COLS) * (CARD_W + SPACE)) * d;
    }

    private float y(int c) {
        return boardTop() + (SPACE + (c / PairsGame.COLS) * (CARD_H + SPACE)) * d;
    }

    private void drawPicture(Canvas canvas, int kind, float cx, float cy, boolean dim) {
        int colour = COLOUR[kind];
        if (dim) colour = (colour & 0xFFFFFF) | 0x66000000;
        picture.setColor(colour);
        ring.setColor(colour);
        float s = 13 * d; // half the picture's size
        path.reset();
        switch (kind) {
            case 0: // circle
                canvas.drawCircle(cx, cy, s * 0.9f, picture);
                return;
            case 1: // square
                r.set(cx - s * 0.8f, cy - s * 0.8f, cx + s * 0.8f, cy + s * 0.8f);
                canvas.drawRoundRect(r, 3 * d, 3 * d, picture);
                return;
            case 2: // triangle
                path.moveTo(cx, cy - s);
                path.lineTo(cx + s, cy + s * 0.8f);
                path.lineTo(cx - s, cy + s * 0.8f);
                break;
            case 3: // diamond
                drawDiamond(canvas, cx, cy, s, picture);
                return;
            case 4: // star
                for (int i = 0; i < 10; i++) {
                    double a = -Math.PI / 2 + i * Math.PI / 5;
                    float rad = i % 2 == 0 ? s : s * 0.45f;
                    float px = cx + (float) (rad * Math.cos(a)), py = cy + (float) (rad * Math.sin(a));
                    if (i == 0) path.moveTo(px, py);
                    else path.lineTo(px, py);
                }
                break;
            case 5: // heart
                path.moveTo(cx, cy + s * 0.85f);
                path.cubicTo(cx - s * 1.25f, cy + s * 0.05f, cx - s * 0.9f, cy - s * 1.05f, cx, cy - s * 0.4f);
                path.cubicTo(cx + s * 0.9f, cy - s * 1.05f, cx + s * 1.25f, cy + s * 0.05f, cx, cy + s * 0.85f);
                break;
            case 6: // ring
                canvas.drawCircle(cx, cy, s * 0.72f, ring);
                return;
            default: // plus
                float arm = s * 0.32f;
                r.set(cx - arm, cy - s * 0.9f, cx + arm, cy + s * 0.9f);
                canvas.drawRoundRect(r, 2 * d, 2 * d, picture);
                r.set(cx - s * 0.9f, cy - arm, cx + s * 0.9f, cy + arm);
                canvas.drawRoundRect(r, 2 * d, 2 * d, picture);
                return;
        }
        path.close();
        canvas.drawPath(path, picture);
    }

    private void drawDiamond(Canvas canvas, float cx, float cy, float s, Paint paint) {
        path.reset();
        path.moveTo(cx, cy - s);
        path.lineTo(cx + s * 0.75f, cy);
        path.lineTo(cx, cy + s);
        path.lineTo(cx - s * 0.75f, cy);
        path.close();
        canvas.drawPath(path, paint);
    }
}
