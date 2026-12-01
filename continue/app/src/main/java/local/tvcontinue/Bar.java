package local.tvcontinue;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

/** A progress bar: a faint track and a white fill. Hidden when there's no progress to show. */
public final class Bar extends View {
    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private float fraction = -1;
    private boolean rounded = true;

    public Bar(Context c, AttributeSet a) {
        super(c, a);
        track.setColor(0x47FFFFFF);
        fill.setColor(0xFFFFFFFF);
    }

    /** Square ends: the card's own rounded corners already clip the bar. */
    void setRounded(boolean value) {
        rounded = value;
    }

    /** 0 to 1; below 0 hides the bar (keeping its space). */
    void setFraction(float f) {
        fraction = f;
        setVisibility(f < 0 ? INVISIBLE : VISIBLE);
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (fraction < 0) return;
        float h = getHeight(), radius = rounded ? h / 2f : 0;
        r.set(0, 0, getWidth(), h);
        canvas.drawRoundRect(r, radius, radius, track);
        r.right = Math.max(rounded ? h : 2, getWidth() * fraction);
        canvas.drawRoundRect(r, radius, radius, fill);
    }
}
