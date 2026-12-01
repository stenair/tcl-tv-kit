package local.tvcontinue;

import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;

import java.util.HashMap;
import java.util.Map;

/**
 * The small app mark that leads a mixed Continue card's line under its title (the artwork stays clean): the app's
 * own mark in its colour, on the dark page. Drawn here rather than taken from the apps' launcher icons, which differ
 * wildly on a TV (Netflix's is the whole wordmark on white) and load a moment after the cards. Unknown apps fall back
 * to their icon.
 */
final class Badges {
    private static final Map<String, Drawable.ConstantState> CACHE = new HashMap<>();

    private Badges() {
    }

    static Drawable forPackage(Context c, String pkg) {
        Drawable.ConstantState cached = CACHE.get(pkg);
        if (cached != null) return cached.newDrawable(c.getResources());
        Drawable d = make(c, pkg);
        if (d != null && d.getConstantState() != null) CACHE.put(pkg, d.getConstantState());
        return d;
    }

    private static Drawable make(Context c, String pkg) {
        switch (pkg) {
            case Apps.NETFLIX: return c.getDrawable(R.drawable.badge_netflix);
            case Apps.STREMIO: return c.getDrawable(R.drawable.badge_stremio);
            case Apps.YOUTUBE: return c.getDrawable(R.drawable.badge_youtube);
            case Apps.PRIME: return new TextMark(c, "prime", 0xFF1FB8FF, true);
            case Apps.SEVEN_PLUS: return new TextMark(c, "7+", 0xFFFF3B3B, false);
            case Apps.TEN: return new TextMark(c, "10", 0xFF5B9BFF, false);
            case Apps.NINE_NOW: return new TextMark(c, "9", 0xFF35C2F0, false);
            default:
                try {
                    return c.getPackageManager().getApplicationIcon(pkg);
                } catch (PackageManager.NameNotFoundException e) {
                    return null;
                }
        }
    }

    /** A short wordmark in the app's colour, sized to the badge; Prime Video's gets its smile underneath. */
    static final class TextMark extends Drawable {
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path smile = new Path();
        private final Rect measured = new Rect();
        private final String word;
        private final boolean withSmile;
        private final Context context;
        private final int color;

        TextMark(Context c, String word, int color, boolean withSmile) {
            this.context = c;
            this.word = word;
            this.color = color;
            this.withSmile = withSmile;
            Typeface face = null;
            try {
                face = c.getResources().getFont(R.font.outfit_medium);
            } catch (RuntimeException ignored) {
                // The default typeface still reads.
            }
            text.setTypeface(face != null ? face : Typeface.DEFAULT_BOLD);
            text.setColor(color);
            text.setTextAlign(Paint.Align.CENTER);
            stroke.setColor(color);
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeCap(Paint.Cap.ROUND);
        }

        @Override
        public void draw(Canvas canvas) {
            Rect b = getBounds();
            float w = b.width(), h = b.height();
            // As large as fits: at most 70% of the height, and the word within 92% of the width.
            float size = h * 0.7f;
            text.setTextSize(size);
            float width = text.measureText(word);
            if (width > w * 0.92f) {
                size *= w * 0.92f / width;
                text.setTextSize(size);
            }
            text.getTextBounds(word, 0, word.length(), measured);
            float cx = b.left + w / 2f;
            float textH = measured.height();
            float smileGap = withSmile ? size * 0.32f : 0f;
            float baseline = b.top + (h - textH - smileGap) / 2f + textH;
            canvas.drawText(word, cx, baseline, text);
            if (withSmile) {
                float sw = text.measureText(word);
                float left = cx - sw * 0.42f, right = cx + sw * 0.38f, y = baseline + size * 0.16f;
                stroke.setStrokeWidth(Math.max(1f, size * 0.11f));
                smile.reset();
                smile.moveTo(left, y);
                smile.quadTo(cx, y + size * 0.22f, right, y);
                canvas.drawPath(smile, stroke);
            }
        }

        /** A natural size for an ImageView sized by height: 16 dp tall, as wide as the word needs. */
        @Override
        public int getIntrinsicHeight() {
            return Math.round(16 * context.getResources().getDisplayMetrics().density);
        }

        @Override
        public int getIntrinsicWidth() {
            float ratio = word.length() >= 4 ? 2.3f : word.length() == 2 ? 1.35f : 0.9f;
            return Math.round(getIntrinsicHeight() * ratio);
        }

        @Override
        public void setAlpha(int alpha) {
            text.setAlpha(alpha);
            stroke.setAlpha(alpha);
        }

        @Override
        public void setColorFilter(ColorFilter cf) {
            text.setColorFilter(cf);
            stroke.setColorFilter(cf);
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }

        @Override
        public ConstantState getConstantState() {
            return new ConstantState() {
                @Override
                public Drawable newDrawable() {
                    return new TextMark(context, word, color, withSmile);
                }

                @Override
                public int getChangingConfigurations() {
                    return 0;
                }
            };
        }
    }
}
