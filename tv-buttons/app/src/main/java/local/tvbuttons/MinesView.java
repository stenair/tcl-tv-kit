package local.tvbuttons;

import android.annotation.SuppressLint;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;

/**
 * Mines in the corner panel: a 9 x 9 board with 10 mines. Arrows move the cursor, OK digs (on an open number with its
 * flags placed: opens the rest around it), a held OK flags. The board is kept while hidden and across restarts;
 * games won and played in prefs "games" ({@code mines_won}, {@code mines_played}).
 */
@SuppressLint("ViewConstructor") // made in code, never from a layout
final class MinesView extends GameView implements GameOverlay.Recorded {
    private static final int COLS = 9, ROWS = 9, MINES = 10;
    private static final float CELL = 25, SPACE = 2;
    static final String STATE = "mines_state", WON = "mines_won", PLAYED = "mines_played";
    /** Number colours, 1 to 8. */
    private static final int[] NUMBER = {0xFF64B5FF, 0xFF6BD68B, 0xFFFF6B6B, 0xFFB28CFF, 0xFFFFA94D, 0xFF4DD4D4,
            0xFFEDEDED, 0xFFA0A0A0};

    private final MinesGame game;
    private final Paint closed = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint opened = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint boom = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint numberText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint flagFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pole = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mineFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint cursor = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private int at;

    MinesView(GameOverlay host) {
        super(host);
        game = new MinesGame(COLS, ROWS, MINES, host.random);
        String saved = prefs().getString(STATE, null);
        if (saved != null) game.load(saved);
        at = game.cell(COLS / 2, ROWS / 2);
        closed.setColor(0x47FFFFFF);
        opened.setColor(0x0DFFFFFF);
        boom.setColor(0xFFFF453A);
        numberText.setTextAlign(Paint.Align.CENTER);
        numberText.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        numberText.setTextSize(15 * d);
        flagFill.setColor(0xFFFF5C5C);
        pole.setColor(0xE6FFFFFF);
        pole.setStrokeWidth(1.6f * d);
        pole.setStrokeCap(Paint.Cap.ROUND);
        mineFill.setColor(0xF2FFFFFF);
        cursor.setStyle(Paint.Style.STROKE);
        cursor.setStrokeWidth(2 * d);
        cursor.setColor(0xF2FFFFFF);
    }

    @Override
    String id() {
        return "mines";
    }

    @Override
    float boardWidthDp() {
        return COLS * CELL + (COLS + 1) * SPACE;
    }

    @Override
    float boardHeightDp() {
        return ROWS * CELL + (ROWS + 1) * SPACE;
    }

    @Override
    public String record() {
        int played = prefs().getInt(PLAYED, 0);
        return played > 0 ? "Won " + prefs().getInt(WON, 0) + " of " + played : "";
    }

    @Override
    boolean inProgress() {
        return game.inProgress();
    }

    @Override
    void restart() {
        game.newGame();
        at = game.cell(COLS / 2, ROWS / 2);
        save();
        invalidate();
    }

    @Override
    boolean hasNewButton() {
        return true;
    }

    @Override
    boolean holdsOk() {
        return true; // OK digs on release; held, it flags
    }

    @Override
    void arrow(int dir, int repeat) {
        int x = game.x(at), y = game.y(at);
        if (dir == DOWN && y == ROWS - 1) {
            if (repeat == 0) enterButton(); // a held Down stops at the bottom row
            return;
        }
        if (dir == UP) y = Math.max(0, y - 1);
        else if (dir == DOWN) y = Math.min(ROWS - 1, y + 1);
        else if (dir == LEFT) x = Math.max(0, x - 1);
        else x = Math.min(COLS - 1, x + 1);
        at = game.cell(x, y);
        invalidate();
    }

    @Override
    void ok() {
        if (game.over()) {
            game.newGame();
            at = game.cell(COLS / 2, ROWS / 2);
        } else {
            MinesGame.Result result = game.dig(at);
            if (result == MinesGame.Result.LOST || result == MinesGame.Result.WON) {
                prefs().edit().putInt(PLAYED, prefs().getInt(PLAYED, 0) + 1)
                        .putInt(WON, prefs().getInt(WON, 0) + (result == MinesGame.Result.WON ? 1 : 0)).apply();
            }
        }
        save();
        invalidate();
    }

    @Override
    void okLong() {
        if (game.toggleFlag(at)) {
            save();
            invalidate();
        }
    }

    private void save() {
        prefs().edit().putString(STATE, game.save()).apply();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        String status;
        int colour = 0xF2FFFFFF;
        if (game.lost) {
            status = "BOOM";
            colour = 0xFFFF6B6B;
        } else if (game.won) {
            status = "CLEARED";
            colour = 0xFF6BD68B;
        } else {
            int left = game.flagsLeft();
            status = left == 1 ? "1 mine left" : left + " mines left";
        }
        String hint = game.over() ? "OK: new board   ·   " + host.backHint()
                : "OK digs · Hold OK flags · " + host.backHint();
        drawPanel(canvas, "MINES", status, colour, hint);

        float u = d, size = CELL * u, round = 4.5f * u;
        for (int c = 0; c < COLS * ROWS; c++) {
            float x = x(c), y = y(c), cx = x + size / 2, cy = y + size / 2;
            r.set(x, y, x + size, y + size);
            boolean showMine = game.mine[c] && game.lost;
            if (game.open[c] || showMine) {
                canvas.drawRoundRect(r, round, round, c == game.exploded ? boom : opened);
                if (game.mine[c]) {
                    if (game.flag[c]) drawFlag(canvas, cx, cy);
                    else drawMine(canvas, cx, cy);
                } else if (game.near[c] > 0) {
                    numberText.setColor(NUMBER[game.near[c] - 1]);
                    canvas.drawText(Integer.toString(game.near[c]), cx, cy + numberText.getTextSize() * 0.36f,
                            numberText);
                }
            } else {
                canvas.drawRoundRect(r, round, round, closed);
                if (game.flag[c]) drawFlag(canvas, cx, cy);
            }
        }
        if (!onButton()) {
            float x = x(at), y = y(at), out = 1.5f * u;
            r.set(x - out, y - out, x + size + out, y + size + out);
            canvas.drawRoundRect(r, round + out, round + out, cursor);
        }
    }

    private float x(int c) {
        return boardLeft() + (SPACE + game.x(c) * (CELL + SPACE)) * d;
    }

    private float y(int c) {
        return boardTop() + (SPACE + game.y(c) * (CELL + SPACE)) * d;
    }

    private void drawFlag(Canvas canvas, float cx, float cy) {
        float u = d;
        canvas.drawLine(cx - 3.5f * u, cy - 7 * u, cx - 3.5f * u, cy + 7 * u, pole);
        path.reset();
        path.moveTo(cx - 3 * u, cy - 7 * u);
        path.lineTo(cx + 6 * u, cy - 3.5f * u);
        path.lineTo(cx - 3 * u, cy);
        path.close();
        canvas.drawPath(path, flagFill);
    }

    private void drawMine(Canvas canvas, float cx, float cy) {
        float u = d;
        canvas.drawCircle(cx, cy, 5 * u, mineFill);
        canvas.drawLine(cx - 8 * u, cy, cx + 8 * u, cy, pole);
        canvas.drawLine(cx, cy - 8 * u, cx, cy + 8 * u, pole);
    }
}
