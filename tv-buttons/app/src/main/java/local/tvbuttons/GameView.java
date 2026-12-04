package local.tvbuttons;

import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.KeyEvent;
import android.view.View;

/**
 * One screen of the games window: the picker or a game. The turn-based games draw in a small see-through panel in
 * the bottom-left corner (the camera window is bottom-right); Snake takes the whole screen. They draw only when
 * something changes, so an open game waiting for a press costs nothing.
 *
 * <p>Keys: {@link GameOverlay#onKey} takes the opening button (close) and Back (one step back) first; the rest
 * comes here. OK either acts on its press, or, for screens that use a held OK ({@link #holdsOk()}), on its release or
 * when held. A screen ignores a release whose press it didn't see (the picker opens a game on OK's release, so the
 * game never sees that OK).
 *
 * <p>A game with a cursor can have a New game button under its board ({@link #hasNewButton()}): Down from the bottom
 * row reaches it, Up leaves it, and it takes two OKs (the first asks), so a stray press never throws a game away.
 */
abstract class GameView extends View {
    static final int UP = 0, RIGHT = 1, DOWN = 2, LEFT = 3;
    /** The panel's padding, header (name and score) and footer (hint) heights, and the gaps around the board; dp. */
    static final float PAD = 18, TOP = 16, HEADER = 24, GAP = 12, FOOTER = 18, BOTTOM = 14;
    /** The New game button's height, and the space it takes under the board; dp. */
    private static final float BUTTON = 26, BUTTON_ROW = BUTTON + 10;

    final GameOverlay host;
    final float d;
    final RectF r = new RectF();
    final Paint panel = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Paint panelEdge = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Paint nameText = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Paint scoreText = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Paint hintText = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Paint box = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Paint boxTitle = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Paint boxLine = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Paint buttonFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Paint buttonEdge = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Paint buttonText = new Paint(Paint.ANTI_ALIAS_FLAG);
    boolean backDown;
    private boolean okDown, okHeld;
    /** The cursor is on the New game button / its first OK has been pressed. */
    private boolean onButton, buttonArmed;

    GameView(GameOverlay host) {
        super(host.context);
        this.host = host;
        d = host.context.getResources().getDisplayMetrics().density;
        setFocusable(true);
        setFocusableInTouchMode(true);
        panel.setColor(0xE00B0D10); // dark glass: a little of the picture shows through, the board stays readable
        panelEdge.setStyle(Paint.Style.STROKE);
        panelEdge.setStrokeWidth(Math.max(1, d));
        panelEdge.setColor(0x1FFFFFFF);
        nameText.setColor(0x99FFFFFF);
        nameText.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        nameText.setTextSize(12 * d);
        nameText.setLetterSpacing(0.14f);
        scoreText.setColor(0xF2FFFFFF);
        scoreText.setTextAlign(Paint.Align.RIGHT);
        scoreText.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        scoreText.setTextSize(14 * d);
        scoreText.setLetterSpacing(0.04f);
        hintText.setColor(0x80FFFFFF);
        hintText.setTextAlign(Paint.Align.CENTER);
        hintText.setTextSize(11.5f * d);
        box.setColor(0xE60B0D10);
        boxTitle.setColor(0xFFFFFFFF);
        boxTitle.setTextAlign(Paint.Align.CENTER);
        boxTitle.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        boxTitle.setTextSize(22 * d);
        boxTitle.setLetterSpacing(0.08f);
        boxLine.setColor(0xD9FFFFFF);
        boxLine.setTextAlign(Paint.Align.CENTER);
        boxLine.setTextSize(13 * d);
        buttonEdge.setStyle(Paint.Style.STROKE);
        buttonEdge.setStrokeWidth(2 * d);
        buttonEdge.setColor(0xF2FFFFFF);
        buttonText.setTextAlign(Paint.Align.CENTER);
        buttonText.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        buttonText.setTextSize(12.5f * d);
    }

    /** "snake", "merge"...; "picker" for the picker. */
    abstract String id();

    boolean fullScreen() {
        return false;
    }

    /** The board's size, dp; the panel adds its padding, header and footer around it. */
    abstract float boardWidthDp();

    abstract float boardHeightDp();

    float widthDp() {
        return boardWidthDp() + 2 * PAD;
    }

    float heightDp() {
        return TOP + HEADER + GAP + boardHeightDp() + GAP + (hasNewButton() ? BUTTON_ROW : 0) + FOOTER + BOTTOM;
    }

    /** A New game button under the board (games with a cursor and no other way to start again mid-game). */
    boolean hasNewButton() {
        return false;
    }

    /** The cursor is on the New game button (the game hides its own cursor). */
    final boolean onButton() {
        return onButton;
    }

    /** Down from the board's bottom row: onto the New game button. */
    final void enterButton() {
        onButton = true;
        buttonArmed = false;
        invalidate();
    }

    /** The window is up / gone (stop timers, keep the game). */
    void shown() {
    }

    void hidden() {
    }

    /** Something else took the keys (TCL's quick settings bar) / gave them back. */
    void focusLost() {
    }

    void focusGained() {
    }

    /** Colour copy: the colour buttons play, so they keep no other job while it shows. */
    boolean takesColourKeys() {
        return false;
    }

    void colourKey(int colour) {
    }

    /** True: OK acts on its release ({@link #ok()}) or when held ({@link #okLong()}); false: on its press. */
    boolean holdsOk() {
        return false;
    }

    void arrow(int dir, int repeat) {
    }

    void ok() {
    }

    void okLong() {
        ok();
    }

    /** A game under way, kept until next time: the picker marks it, and holding OK there starts afresh. */
    boolean inProgress() {
        return false;
    }

    /** Drops the kept game while hidden: the next show starts a new one (the picker's hold OK). */
    void restart() {
    }

    SharedPreferences prefs() {
        return host.prefs;
    }

    /** Arrows and OK; true when used. */
    final boolean handleKey(KeyEvent e) {
        boolean down = e.getAction() == KeyEvent.ACTION_DOWN;
        int repeat = e.getRepeatCount();
        if (onButton) return buttonKey(e.getKeyCode(), down, repeat);
        switch (e.getKeyCode()) {
            case KeyEvent.KEYCODE_DPAD_UP:
                if (down) arrow(UP, repeat);
                return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (down) arrow(RIGHT, repeat);
                return true;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                if (down) arrow(DOWN, repeat);
                return true;
            case KeyEvent.KEYCODE_DPAD_LEFT:
                if (down) arrow(LEFT, repeat);
                return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
                if (down) {
                    if (repeat == 0) {
                        okDown = true;
                        okHeld = false;
                        if (!holdsOk()) ok();
                    } else if (okDown && holdsOk() && !okHeld) {
                        okHeld = true; // the first auto-repeat: held about half a second
                        okLong();
                    }
                } else {
                    if (okDown && holdsOk() && !okHeld) ok();
                    okDown = false;
                }
                return true;
            default:
                return false;
        }
    }

    /** A fresh window: forget presses that began elsewhere. */
    void resetKeys() {
        okDown = false;
        okHeld = false;
        backDown = false;
        onButton = false;
        buttonArmed = false;
    }

    /** Keys while the New game button has the cursor: Up leaves, OK on its release asks, then starts afresh. */
    private boolean buttonKey(int code, boolean down, int repeat) {
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_UP:
                if (down && repeat == 0) {
                    onButton = false;
                    buttonArmed = false;
                    invalidate();
                }
                return true;
            case KeyEvent.KEYCODE_DPAD_DOWN:
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
                if (down) {
                    if (repeat == 0) okDown = true;
                } else if (okDown) {
                    okDown = false;
                    if (!buttonArmed) {
                        buttonArmed = true;
                    } else {
                        onButton = false;
                        buttonArmed = false;
                        restart();
                        host.newGame(this);
                    }
                    invalidate();
                }
                return true;
            default:
                return false;
        }
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        return host.onKey(this, event) || super.dispatchKeyEvent(event);
    }

    @Override
    public void onWindowFocusChanged(boolean hasWindowFocus) {
        super.onWindowFocusChanged(hasWindowFocus);
        if (hasWindowFocus) focusGained();
        else focusLost();
    }

    // ---- The panel: background, header, footer, board origin ----

    float boardLeft() {
        return PAD * d;
    }

    float boardTop() {
        return (TOP + HEADER + GAP) * d;
    }

    /** The panel's background, the game's name top-left, {@code score} top-right and {@code hint} at the bottom. */
    void drawPanel(Canvas canvas, String name, String score, int scoreColour, String hint) {
        r.set(0, 0, getWidth(), getHeight());
        float round = 20 * d;
        canvas.drawRoundRect(r, round, round, panel);
        r.inset(panelEdge.getStrokeWidth() / 2, panelEdge.getStrokeWidth() / 2);
        canvas.drawRoundRect(r, round, round, panelEdge);
        float base = (TOP + HEADER * 0.7f) * d;
        canvas.drawText(name, PAD * d, base, nameText);
        if (score != null) {
            scoreText.setColor(scoreColour);
            canvas.drawText(score, getWidth() - PAD * d, base, scoreText);
        }
        if (onButton) hint = "Up: back to the board   ·   " + host.backHint();
        if (hint != null) canvas.drawText(hint, getWidth() / 2f, getHeight() - (BOTTOM + 4) * d, hintText);
        if (hasNewButton()) drawButton(canvas);
    }

    /** The New game button, centred under the board: quiet until the cursor is on it. */
    private void drawButton(Canvas canvas) {
        String label = buttonArmed ? "OK again for a new game" : "New game";
        float w = buttonText.measureText(label) + 32 * d, h = BUTTON * d;
        float cx = getWidth() / 2f, top = boardTop() + (boardHeightDp() + GAP - 2) * d;
        r.set(cx - w / 2, top, cx + w / 2, top + h);
        buttonFill.setColor(onButton ? (buttonArmed ? 0x40FFD24A : 0x33FFFFFF) : 0x14FFFFFF);
        canvas.drawRoundRect(r, h / 2, h / 2, buttonFill);
        if (onButton) {
            buttonEdge.setColor(buttonArmed ? 0xFFFFD24A : 0xF2FFFFFF);
            canvas.drawRoundRect(r, h / 2, h / 2, buttonEdge);
        }
        buttonText.setColor(onButton ? (buttonArmed ? 0xFFFFD24A : 0xFFFFFFFF) : 0x8CFFFFFF);
        canvas.drawText(label, cx, top + h / 2 + 4.5f * d, buttonText);
    }

    /** A message over the middle of the board: game over, all pairs... */
    void drawBox(Canvas canvas, String title, String line) {
        float cx = boardLeft() + boardWidthDp() * d / 2, cy = boardTop() + boardHeightDp() * d / 2;
        float w = Math.min(boardWidthDp() - 16, 250) * d, h = (line != null ? 84 : 56) * d;
        r.set(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2);
        canvas.drawRoundRect(r, 16 * d, 16 * d, box);
        float y = r.top + 36 * d;
        canvas.drawText(title, cx, y, boxTitle);
        if (line != null) canvas.drawText(line, cx, y + 26 * d, boxLine);
    }

    /** 1234 → "1,234". */
    static String number(int n) {
        return String.format(java.util.Locale.ROOT, "%,d", n);
    }
}
