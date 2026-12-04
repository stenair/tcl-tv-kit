package local.tvbuttons;

import android.annotation.SuppressLint;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Handler;
import android.os.Looper;

/**
 * Colour copy in the corner panel: four lights in the remote's order (red, green, yellow, blue). The TV lights a
 * sequence; repeat it on the colour buttons, which do nothing else while it shows (TV Buttons hands them to the game).
 * OK starts; Back closes (the colour buttons can't). A sequence cut short by hiding is shown again from its start.
 * Best score in prefs "games" ({@code colours_best}).
 */
@SuppressLint("ViewConstructor") // made in code, never from a layout
final class ColourCopyView extends GameView implements GameOverlay.Recorded {
    private static final float PAD_SIZE = 52, PAD_SPACE = 14, STATUS = 30;
    private static final long FLASH_MS = 180, START_MS = 650, BLINK_MS = 170;
    /** From the round's last press to the next round's first light: long enough to see the round is done. */
    private static final long NEXT_ROUND_MS = 1300;
    static final String STATE = "colours_state", BEST = "colours_best";
    private static final int[] COLOUR = {0xFFFF453A, 0xFF32D74B, 0xFFFFD60A, 0xFF0A84FF};

    private final ColourCopyGame game;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Paint padFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint padEdge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint padGlow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint status = new Paint(Paint.ANTI_ALIAS_FLAG);
    /** The light on now (sequence, a press or the missed colour blinking); -1 when none. */
    private int lit = -1;
    private int showing, blinks, best;
    private boolean newBest, interrupted;
    /** Between a round copied and the next round's first light. */
    private boolean between;

    private final Runnable lightOn = this::lightOn;
    private final Runnable lightOff = this::lightOff;
    private final Runnable unflash = () -> {
        lit = -1;
        invalidate();
    };
    private final Runnable blink = this::blink;

    ColourCopyView(GameOverlay host) {
        super(host);
        game = new ColourCopyGame(host.random);
        String saved = prefs().getString(STATE, null);
        if (saved != null) game.load(saved);
        best = prefs().getInt(BEST, 0);
        padEdge.setStyle(Paint.Style.STROKE);
        padEdge.setStrokeWidth(1.5f * d);
        status.setColor(0xD9FFFFFF);
        status.setTextAlign(Paint.Align.CENTER);
        status.setTextSize(13.5f * d);
    }

    @Override
    String id() {
        return "colours";
    }

    @Override
    float boardWidthDp() {
        return 4 * PAD_SIZE + 3 * PAD_SPACE;
    }

    @Override
    float boardHeightDp() {
        return PAD_SIZE + STATUS;
    }

    @Override
    public String record() {
        return best > 0 ? "Best " + best : "";
    }

    @Override
    boolean takesColourKeys() {
        return true;
    }

    @Override
    void shown() {
        if (game.phase == ColourCopyGame.Phase.WATCH) play(START_MS);
    }

    @Override
    void hidden() {
        stopLights();
        game.replay();
        save();
    }

    @Override
    boolean inProgress() {
        return game.inProgress();
    }

    @Override
    void restart() {
        game.reset();
        newBest = false;
        save();
    }

    @Override
    void focusLost() {
        if (game.phase == ColourCopyGame.Phase.WATCH || game.phase == ColourCopyGame.Phase.INPUT) {
            stopLights();
            game.replay();
            interrupted = true;
            invalidate();
        }
    }

    @Override
    void focusGained() {
        if (interrupted && game.phase == ColourCopyGame.Phase.WATCH) play(START_MS);
        interrupted = false;
    }

    @Override
    void ok() {
        if (game.phase != ColourCopyGame.Phase.IDLE && game.phase != ColourCopyGame.Phase.OVER) return;
        newBest = false;
        game.start();
        save();
        play(START_MS);
    }

    @Override
    void colourKey(int colour) {
        if (game.phase != ColourCopyGame.Phase.INPUT) return;
        main.removeCallbacks(unflash);
        ColourCopyGame.Result result = game.press(colour);
        lit = colour;
        invalidate();
        switch (result) {
            case RIGHT:
                main.postDelayed(unflash, FLASH_MS);
                break;
            case ROUND_DONE:
                main.postDelayed(unflash, FLASH_MS);
                save();
                play(NEXT_ROUND_MS);
                between = true;
                break;
            case WRONG:
                if (game.score() > best) {
                    best = game.score();
                    newBest = true;
                    prefs().edit().putInt(BEST, best).apply();
                }
                save();
                lit = -1;
                blinks = 0;
                main.postDelayed(blink, FLASH_MS);
                break;
            default:
                break;
        }
    }

    private void save() {
        prefs().edit().putString(STATE, game.save()).apply();
    }

    /** Shows the sequence after {@code delay} ms. */
    private void play(long delay) {
        main.removeCallbacks(lightOn);
        main.removeCallbacks(lightOff);
        showing = 0;
        main.postDelayed(lightOn, delay);
        invalidate();
    }

    private void lightOn() {
        between = false;
        main.removeCallbacks(unflash);
        if (game.phase != ColourCopyGame.Phase.WATCH || showing >= game.sequence.size()) return;
        lit = game.sequence.get(showing);
        invalidate();
        main.postDelayed(lightOff, game.onMs());
    }

    private void lightOff() {
        lit = -1;
        showing++;
        if (showing < game.sequence.size()) main.postDelayed(lightOn, game.gapMs());
        else game.watched();
        invalidate();
    }

    /** After a wrong colour: the colour that was due blinks three times. */
    private void blink() {
        lit = lit < 0 ? game.missed : -1;
        invalidate();
        if (++blinks < 6) main.postDelayed(blink, BLINK_MS);
        else lit = -1;
    }

    private void stopLights() {
        between = false;
        main.removeCallbacks(lightOn);
        main.removeCallbacks(lightOff);
        main.removeCallbacks(unflash);
        main.removeCallbacks(blink);
        lit = -1;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        String score, line, hint;
        int scoreColour = 0xF2FFFFFF;
        switch (game.phase) {
            case WATCH:
                score = "ROUND " + game.sequence.size();
                line = between ? "Got it. Next round…" : "Watch…";
                hint = "Copy with the colour buttons   ·   " + host.backHint();
                break;
            case INPUT:
                score = "ROUND " + game.sequence.size();
                line = "Your turn   " + game.position + " / " + game.sequence.size();
                hint = "Copy with the colour buttons   ·   " + host.backHint();
                break;
            case OVER:
                score = newBest ? "NEW BEST!" : best > 0 ? "BEST " + best : null;
                if (newBest) scoreColour = 0xFF6BD68B;
                line = game.score() == 0 ? "Missed the first light" : game.score() == 1 ? "Missed. 1 round copied"
                        : "Missed. " + game.score() + " rounds copied";
                hint = "OK plays again   ·   " + host.backHint();
                break;
            default:
                score = best > 0 ? "BEST " + best : null;
                line = "Copy the lights with the colour buttons";
                hint = "OK starts   ·   " + host.backHint();
                break;
        }
        drawPanel(canvas, "COLOUR COPY", score, scoreColour, hint);

        float u = d, size = PAD_SIZE * u, top = boardTop();
        for (int i = 0; i < 4; i++) {
            float cx = boardLeft() + (i * (PAD_SIZE + PAD_SPACE) + PAD_SIZE / 2) * u, cy = top + size / 2;
            boolean on = i == lit;
            if (on) {
                padGlow.setColor((COLOUR[i] & 0xFFFFFF) | 0x59000000);
                canvas.drawCircle(cx, cy, size * 0.62f, padGlow);
            }
            padFill.setColor((COLOUR[i] & 0xFFFFFF) | (on ? 0xFF000000 : 0x38000000));
            canvas.drawCircle(cx, cy, size / 2, padFill);
            padEdge.setColor((COLOUR[i] & 0xFFFFFF) | (on ? 0xFF000000 : 0x8C000000));
            canvas.drawCircle(cx, cy, size / 2 - padEdge.getStrokeWidth() / 2, padEdge);
        }
        canvas.drawText(line, boardLeft() + boardWidthDp() * u / 2, top + size + (STATUS - 8) * u, status);
    }
}
