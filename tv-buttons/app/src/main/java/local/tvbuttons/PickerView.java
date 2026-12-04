package local.tvbuttons;

import android.annotation.SuppressLint;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;

/**
 * The game picker: a small, quiet menu in the bottom-left corner. Up/Down choose (the last game played is chosen
 * first), OK or Right plays (a kept game carries on), holding OK starts the game afresh, Back or the opening button
 * closes. Each row shows the game's record, and a dot after the name when a game is under way.
 */
@SuppressLint("ViewConstructor") // made in code, never from a layout
final class PickerView extends GameView {
    private static final float WIDTH = 248, ROW = 38, HEAD = 34, FOOT = 26, EDGE = 10;
    private static final int[] REMOTE = {0xFFFF453A, 0xFF32D74B, 0xFFFFD60A, 0xFF0A84FF};
    private static final int[] MERGE_TILES = {0x2F6F8F, 0x1F9E8F, 0x1F9E8F, 0x2FB36A};

    private final Paint rowFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint record = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glyph = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glyphLine = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private int selected;

    PickerView(GameOverlay host) {
        super(host);
        panel.setColor(0xBF0B0D10); // lighter than a game: it's only passing through
        rowFill.setColor(0x26FFFFFF);
        label.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        label.setTextSize(15 * d);
        record.setColor(0x80FFFFFF);
        record.setTextAlign(Paint.Align.RIGHT);
        record.setTextSize(12 * d);
        glyphLine.setStyle(Paint.Style.STROKE);
        glyphLine.setStrokeWidth(1.6f * d);
        glyphLine.setStrokeCap(Paint.Cap.ROUND);
    }

    @Override
    String id() {
        return "picker";
    }

    @Override
    float boardWidthDp() {
        return WIDTH - 2 * PAD;
    }

    @Override
    float boardHeightDp() {
        return Mappings.GAME_IDS.length * ROW;
    }

    @Override
    float widthDp() {
        return WIDTH;
    }

    @Override
    float heightDp() {
        return HEAD + Mappings.GAME_IDS.length * ROW + FOOT;
    }

    void select(String id) {
        selected = 0;
        for (int i = 0; i < Mappings.GAME_IDS.length; i++) if (Mappings.GAME_IDS[i].equals(id)) selected = i;
        invalidate();
    }

    @Override
    void shown() {
        setAlpha(0f);
        animate().alpha(1f).setDuration(120);
    }

    @Override
    boolean holdsOk() {
        return true; // open the game on OK's release, so the game never sees that OK
    }

    @Override
    void ok() {
        host.openGame(Mappings.GAME_IDS[selected], true);
    }

    @Override
    void okLong() {
        host.openGame(Mappings.GAME_IDS[selected], true, true);
    }

    @Override
    void arrow(int dir, int repeat) {
        int n = Mappings.GAME_IDS.length;
        if (dir == UP) selected = (selected + n - 1) % n;
        else if (dir == DOWN) selected = (selected + 1) % n;
        else if (dir == RIGHT && repeat == 0) {
            ok();
            return;
        }
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        r.set(0, 0, getWidth(), getHeight());
        float round = 18 * d;
        canvas.drawRoundRect(r, round, round, panel);
        r.inset(panelEdge.getStrokeWidth() / 2, panelEdge.getStrokeWidth() / 2);
        canvas.drawRoundRect(r, round, round, panelEdge);
        canvas.drawText("GAMES", PAD * d, 22 * d, nameText);

        for (int i = 0; i < Mappings.GAME_IDS.length; i++) {
            String id = Mappings.GAME_IDS[i];
            float top = (HEAD + i * ROW) * d, mid = top + ROW * d / 2;
            boolean on = i == selected;
            if (on) {
                r.set(EDGE * d, top + 2 * d, getWidth() - EDGE * d, top + (ROW - 2) * d);
                canvas.drawRoundRect(r, 11 * d, 11 * d, rowFill);
            }
            drawGlyph(canvas, id, (PAD + 9) * d, mid, on);
            label.setColor(on ? 0xFFFFFFFF : 0xB3FFFFFF);
            String name = host.name(id);
            canvas.drawText(name, (PAD + 28) * d, mid + 5 * d, label);
            if (host.inProgress(id)) { // a game kept for next time
                glyph.setColor(0x6BD68B | (on ? 0xFF : 0xB3) << 24);
                canvas.drawCircle((PAD + 28 + 7) * d + label.measureText(name), mid, 2.6f * d, glyph);
            }
            String rec = host.record(id);
            if (!rec.isEmpty()) canvas.drawText(rec, getWidth() - PAD * d, mid + 4 * d, record);
        }
        String hint = host.inProgress(Mappings.GAME_IDS[selected]) ? "OK resumes   ·   Hold OK: new game"
                : "OK plays   ·   Back closes";
        canvas.drawText(hint, getWidth() / 2f, getHeight() - 11 * d, hintText);
    }

    /** A tiny picture of each game, 18 dp across, centred on (cx, cy). */
    private void drawGlyph(Canvas canvas, String id, float cx, float cy, boolean on) {
        int alpha = on ? 0xFF : 0xB3;
        float u = d;
        switch (id) {
            case "snake":
                glyph.setColor(0x34E07A | alpha << 24);
                for (int k = 0; k < 3; k++) {
                    float x = cx - 7 * u + k * 5 * u;
                    r.set(x, cy - 2 * u, x + 4.4f * u, cy + 2.4f * u);
                    canvas.drawRoundRect(r, 1.4f * u, 1.4f * u, glyph);
                }
                glyph.setColor(0xFF4757 | alpha << 24);
                canvas.drawCircle(cx + 7.5f * u, cy - 5 * u, 2 * u, glyph);
                break;
            case "merge":
                for (int k = 0; k < 4; k++) {
                    float x = cx - 8 * u + (k % 2) * 8.6f * u, y = cy - 8 * u + (k / 2) * 8.6f * u;
                    glyph.setColor(MERGE_TILES[k] | alpha << 24);
                    r.set(x, y, x + 7.4f * u, y + 7.4f * u);
                    canvas.drawRoundRect(r, 1.8f * u, 1.8f * u, glyph);
                }
                break;
            case "mines":
                glyphLine.setColor(0xFFFFFF | (on ? 0xCC : 0x80) << 24);
                canvas.drawLine(cx - 3 * u, cy - 8 * u, cx - 3 * u, cy + 8 * u, glyphLine);
                path.reset();
                path.moveTo(cx - 2.5f * u, cy - 8 * u);
                path.lineTo(cx + 7 * u, cy - 4.5f * u);
                path.lineTo(cx - 2.5f * u, cy - 1 * u);
                path.close();
                glyph.setColor(0xFF5C5C | alpha << 24);
                canvas.drawPath(path, glyph);
                break;
            case "pairs":
                glyph.setColor(0x4DA3FF | alpha << 24);
                r.set(cx - 9 * u, cy - 7 * u, cx - 0.6f * u, cy + 7 * u);
                canvas.drawRoundRect(r, 2 * u, 2 * u, glyph);
                glyph.setColor(0xFF7EB6 | alpha << 24);
                r.set(cx + 0.6f * u, cy - 7 * u, cx + 9 * u, cy + 7 * u);
                canvas.drawRoundRect(r, 2 * u, 2 * u, glyph);
                break;
            default: // colours: the remote's four
                for (int k = 0; k < 4; k++) {
                    glyph.setColor(REMOTE[k] & 0xFFFFFF | alpha << 24);
                    canvas.drawCircle(cx - 7.5f * u + k * 5 * u, cy, 2.2f * u, glyph);
                }
                break;
        }
    }
}
