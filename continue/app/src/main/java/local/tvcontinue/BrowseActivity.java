package local.tvcontinue;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.net.TrafficStats;
import android.os.Looper;
import android.os.Parcelable;
import android.os.Process;
import android.util.Log;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Page 2 of Home: a slim rail of apps on the left (All, then each app with something to show), and on the right
 * Continue watching plus the apps' own lists. Left from a row's first card opens the rail, moving in the rail filters
 * at once, Right goes back. Up from the top row or Back returns to Home.
 */
public final class BrowseActivity extends Activity {
    /** Optional String[]: the apps to show, in rail order (the launcher's Home order). */
    static final String EXTRA_APPS = "local.tvcontinue.extra.APPS";
    private static final long FILTER_DELAY = 150, BACKDROP_DELAY = 250;
    /** The last read, drawn at once on the next open while a fresh read runs. */
    private static volatile Rules.Model last;

    private final ExecutorService loader = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Map<String, Drawable> icons = new HashMap<>();
    private final Map<String, Drawable> banners = new HashMap<>();
    private final RecyclerView.RecycledViewPool cardPool = new RecyclerView.RecycledViewPool();
    private Posters posters;
    private Rules.Model model;
    private List<String> order = Apps.HOME_ORDER;
    /** The rail's choice: null is All. */
    private String filter;
    private String railFocus = "";
    /** Where the rail was opened from, to return there when the filter didn't change. */
    private String railFromFilter;
    private int railFromRow = -1;
    private boolean railOpen, moved;
    private int cardWidthPx, backdropWidthPx;
    /** The focused entry's artwork: the backdrop first, its card image as the fallback. */
    private String[] pendingBackdrop = {};

    private RecyclerView rows;
    private LinearLayout rail;
    private View dim;
    private TextView kicker, heroTitle, heroSub, heroDesc, empty;
    private Bar heroBar;
    private ImageView backdrop;

    private final Runnable filterTask = this::applyRailFocus;
    private final Runnable backdropTask = () -> {
        if (Posters.candidates(pendingBackdrop).isEmpty()) {
            backdrop.setTag(R.id.poster_key, null);
            backdrop.animate().alpha(0f).setDuration(200).start();
        } else {
            posters.load(backdrop, backdropWidthPx, pendingBackdrop);
        }
    };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_browse);
        posters = Posters.get(this);
        cardWidthPx = getResources().getDimensionPixelSize(R.dimen.card_w);
        backdropWidthPx = getResources().getDimensionPixelSize(R.dimen.backdrop_w);
        rows = findViewById(R.id.rows);
        rail = findViewById(R.id.rail);
        dim = findViewById(R.id.dim);
        kicker = findViewById(R.id.kicker);
        heroTitle = findViewById(R.id.heroTitle);
        heroSub = findViewById(R.id.heroSub);
        heroDesc = findViewById(R.id.heroDesc);
        heroBar = findViewById(R.id.heroBar);
        backdrop = findViewById(R.id.backdrop);
        empty = findViewById(R.id.empty);
        rows.setLayoutManager(new TopAligned(this));
        rows.setItemAnimator(null);
        readOrder(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        readOrder(intent);
    }

    @Override
    protected void onStart() {
        super.onStart();
        // Every visit starts on All with the first card focused, and redraws from a fresh read.
        moved = false;
        filter = null;
        closeRail(false);
        Rules.Model cached = last;
        if (cached != null) show(cached);
        reload();
    }

    @Override
    protected void onStop() {
        super.onStop();
        posters.releaseMemory();
        // The app's whole network use (artwork only) since the TV started: the figure the kit's docs quote.
        long kb = TrafficStats.getUidRxBytes(Process.myUid()) / 1024;
        if (kb >= 0) Log.i(TvSource.TAG, "closed; artwork downloaded since the TV started: " + kb + " KB");
    }

    @Override
    protected void onDestroy() {
        loader.shutdownNow();
        ui.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    private void readOrder(Intent i) {
        String[] a = i == null ? null : i.getStringArrayExtra(EXTRA_APPS);
        order = a != null && a.length > 0 ? Arrays.asList(a) : Apps.HOME_ORDER;
    }

    private void reload() {
        List<String> o = order;
        Context appContext = getApplicationContext();
        loader.execute(() -> {
            Rules.Model m;
            try {
                m = Catalog.load(appContext, o);
            } catch (RuntimeException e) {
                Log.w(TvSource.TAG, "read failed: " + e.getClass().getSimpleName());
                m = new Rules.Model();
            }
            Map<String, Drawable> ic = Catalog.icons(appContext, m);
            Rules.Model fresh = m;
            ui.post(() -> {
                if (isDestroyed()) return;
                icons.putAll(ic);
                last = fresh;
                // Redraw only while the owner hasn't started moving, so a late read never pulls focus away.
                if (model == null || (!moved && !fresh.signature().equals(model.signature()))) show(fresh);
                else buildRail();
            });
        });
    }

    private void show(Rules.Model m) {
        model = m;
        buildRail();
        if (m.needsPermission || (m.continueAll.isEmpty() && m.apps.isEmpty())) {
            rows.setAdapter(null);
            empty.setText(m.needsPermission ? R.string.needs_permission : R.string.nothing);
            empty.setVisibility(View.VISIBLE);
            hero(null, null);
            return;
        }
        empty.setVisibility(View.GONE);
        if (filter != null && m.app(filter) == null) filter = null;
        setRows();
        rows.post(() -> focusFirstCard(6));
    }

    private void setRows() {
        List<Rules.Row> list = Rules.view(model, filter);
        rows.setAdapter(new RowsAdapter(list));
        rows.scrollToPosition(0);
        if (!list.isEmpty() && !list.get(0).items.isEmpty()) hero(list.get(0).items.get(0), list.get(0));
        else hero(null, null);
    }

    /** Puts focus on the first card of the top row; the nested row may need a layout pass or two first. */
    private void focusFirstCard(int tries) {
        focusCard(0, 0, tries);
    }

    /** Focuses one card, scrolling its row into view (and along) first if needed. */
    private void focusCard(int row, int card, int tries) {
        if (railOpen || isDestroyed()) return;
        RecyclerView.ViewHolder h = rows.findViewHolderForAdapterPosition(row);
        View v = null;
        if (h instanceof RowHolder) {
            RecyclerView.LayoutManager lm = ((RowHolder) h).cards.getLayoutManager();
            if (lm != null) v = lm.findViewByPosition(card);
        }
        if (v != null) {
            v.requestFocus();
            return;
        }
        if (tries <= 0) {
            if (row != 0 || card != 0) focusCard(0, 0, 3);
            return;
        }
        if (h instanceof RowHolder) {
            ((RowHolder) h).cards.scrollToPosition(card);
        } else {
            LinearLayoutManager lm = (LinearLayoutManager) rows.getLayoutManager();
            if (lm != null) lm.scrollToPositionWithOffset(row, 0);
        }
        rows.postDelayed(() -> focusCard(row, card, tries - 1), 30);
    }

    // ---------------------------------------------------------------- keys

    /**
     * The page's D-pad, handled here rather than by Android's focus search (which, moving up into a row, picks that
     * row's last visible card):
     * Up/Down go to the card nearest the one you're on in the row above or below; Up on the top row returns Home,
     * Down on the bottom row stays. Left on a row's first card opens the rail; Right on its last card stays (it never
     * jumps to another row). Back first returns to the start (top row, first card), then Home. Held keys repeat
     * moves but never leave the page or open the rail.
     */
    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        int code = e.getKeyCode();
        boolean down = e.getAction() == KeyEvent.ACTION_DOWN;
        boolean first = e.getRepeatCount() == 0;
        if (railOpen) {
            switch (code) {
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                case KeyEvent.KEYCODE_DPAD_CENTER:
                case KeyEvent.KEYCODE_ENTER:
                case KeyEvent.KEYCODE_NUMPAD_ENTER:
                    if (down && first) {
                        ui.removeCallbacks(filterTask);
                        applyRailFocus();
                        closeRail(true);
                    }
                    return true;
                case KeyEvent.KEYCODE_BACK:
                case KeyEvent.KEYCODE_ESCAPE:
                    if (!down) closeRail(true);
                    return true;
                case KeyEvent.KEYCODE_DPAD_LEFT:
                    return true;
                case KeyEvent.KEYCODE_DPAD_UP:
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    if (atRailEnd(code)) return true;
                    break;
                default:
                    break;
            }
            return super.dispatchKeyEvent(e);
        }
        View f = getCurrentFocus();
        int row = rowIndex(f), card = cardIndex(f);
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_DPAD_DOWN: {
                if (row < 0) break;
                if (down) {
                    moved = true;
                    boolean up = code == KeyEvent.KEYCODE_DPAD_UP;
                    if (up && row == 0) {
                        if (first) finish();
                    } else if (up || row < rowCount() - 1) {
                        moveToRow(f, up ? row - 1 : row + 1);
                    }
                }
                return true;
            }
            case KeyEvent.KEYCODE_DPAD_LEFT:
                if (down) moved = true;
                if (card == 0) {
                    if (down && first && model != null && !model.apps.isEmpty()) openRail(row);
                    return true;
                }
                break;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (down) moved = true;
                if (card >= 0 && card == cardCount(f) - 1) return true;
                break;
            case KeyEvent.KEYCODE_BACK:
            case KeyEvent.KEYCODE_ESCAPE:
                if (row > 0 || card > 0) {
                    if (!down) toStart();
                    return true;
                }
                break;
            case KeyEvent.KEYCODE_MENU:
                if (down && first && f != null) f.performLongClick();
                return true;
            default:
                break;
        }
        return super.dispatchKeyEvent(e);
    }

    private int rowCount() {
        RecyclerView.Adapter<?> a = rows.getAdapter();
        return a == null ? 0 : a.getItemCount();
    }

    private static int cardCount(View card) {
        RecyclerView.Adapter<?> a = ((RecyclerView) card.getParent()).getAdapter();
        return a == null ? 0 : a.getItemCount();
    }

    /** Up or Down: the card in the target row nearest, left to right, to the one focused now. */
    private void moveToRow(View from, int target) {
        int[] at = new int[2];
        from.getLocationOnScreen(at);
        float x = at[0] + from.getWidth() / 2f;
        if (focusNearest(target, x)) return;
        LinearLayoutManager lm = (LinearLayoutManager) rows.getLayoutManager();
        if (lm != null) lm.scrollToPositionWithOffset(target, 0);
        rows.post(() -> {
            if (!focusNearest(target, x)) focusCard(target, 0, 4);
        });
    }

    private boolean focusNearest(int row, float x) {
        RecyclerView.ViewHolder h = rows.findViewHolderForAdapterPosition(row);
        if (!(h instanceof RowHolder)) return false;
        RecyclerView cards = ((RowHolder) h).cards;
        // Cards scrolled in under the closed rail don't count: focusing one would scroll the row back.
        int minX = getResources().getDimensionPixelSize(R.dimen.rail_closed);
        int[] at = new int[2];
        View best = null;
        float bestDistance = Float.MAX_VALUE;
        for (int i = 0; i < cards.getChildCount(); i++) {
            View c = cards.getChildAt(i);
            c.getLocationOnScreen(at);
            float cx = at[0] + c.getWidth() / 2f;
            if (cx < minX) continue;
            float d = Math.abs(cx - x);
            if (d < bestDistance) {
                bestDistance = d;
                best = c;
            }
        }
        if (best == null) return false;
        best.requestFocus();
        return true;
    }

    /** Back: to the top row's first card, rows scrolled back to their starts. */
    private void toStart() {
        setRows();
        rows.post(() -> focusFirstCard(6));
    }

    /** The focused card's row, or -1. */
    private int rowIndex(View f) {
        View v = f;
        while (v != null) {
            ViewParent p = v.getParent();
            if (p == rows) return rows.getChildAdapterPosition(v);
            v = p instanceof View ? (View) p : null;
        }
        return -1;
    }

    /** The focused card's place in its row, or -1. */
    private static int cardIndex(View f) {
        if (f == null || !(f.getParent() instanceof RecyclerView)) return -1;
        RecyclerView cards = (RecyclerView) f.getParent();
        return cards.getId() == R.id.cards ? cards.getChildAdapterPosition(f) : -1;
    }

    // ---------------------------------------------------------------- rail

    private void buildRail() {
        rail.removeAllViews();
        if (model == null || model.apps.isEmpty()) return;
        addRailItem("", getString(R.string.all), getDrawable(R.drawable.ic_all));
        for (Rules.App a : model.apps) addRailItem(a.pkg, a.label, icons.get(a.pkg));
        updateRail();
    }

    private void addRailItem(String pkg, String label, Drawable icon) {
        View v = getLayoutInflater().inflate(R.layout.rail_item, rail, false);
        ((ImageView) v.findViewById(R.id.icon)).setImageDrawable(icon);
        ((TextView) v.findViewById(R.id.name)).setText(label);
        v.setTag(pkg);
        v.setOnFocusChangeListener((view, has) -> {
            if (!has || !railOpen) return;
            railFocus = (String) view.getTag();
            ui.removeCallbacks(filterTask);
            ui.postDelayed(filterTask, FILTER_DELAY);
        });
        rail.addView(v);
    }

    private void updateRail() {
        String current = filter == null ? "" : filter;
        for (int i = 0; i < rail.getChildCount(); i++) {
            View v = rail.getChildAt(i);
            v.setActivated(current.equals(v.getTag()));
            v.findViewById(R.id.name).setVisibility(railOpen ? View.VISIBLE : View.GONE);
            v.setFocusable(railOpen);
        }
    }

    /** Opens the rail from a row's first card; closing it without changing the filter returns there. */
    private void openRail(int fromRow) {
        railFromRow = fromRow;
        railFromFilter = filter;
        railOpen = true;
        rail.getLayoutParams().width = getResources().getDimensionPixelSize(R.dimen.rail_open);
        rail.requestLayout();
        rows.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        dim.setVisibility(View.VISIBLE);
        dim.animate().alpha(1f).setDuration(120).start();
        updateRail();
        String current = filter == null ? "" : filter;
        for (int i = 0; i < rail.getChildCount(); i++) {
            if (current.equals(rail.getChildAt(i).getTag())) rail.getChildAt(i).requestFocus();
        }
    }

    private void closeRail(boolean focusCards) {
        boolean wasOpen = railOpen;
        railOpen = false;
        ui.removeCallbacks(filterTask);
        rail.getLayoutParams().width = getResources().getDimensionPixelSize(R.dimen.rail_closed);
        rail.requestLayout();
        rows.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        dim.animate().alpha(0f).setDuration(120).withEndAction(() -> {
            if (!railOpen) dim.setVisibility(View.GONE);
        }).start();
        updateRail();
        if (wasOpen && focusCards) {
            boolean same = Objects.equals(filter, railFromFilter) && railFromRow >= 0;
            int row = same ? railFromRow : 0;
            rows.post(() -> focusCard(row, 0, 6));
        }
    }

    /** Filters to the focused rail item (after a short pause, so moving through the rail stays smooth). */
    private void applyRailFocus() {
        if (model == null) return;
        String pkg = railFocus.isEmpty() ? null : railFocus;
        if (Objects.equals(pkg, filter)) return;
        filter = pkg;
        setRows();
        updateRail();
    }

    private boolean atRailEnd(int code) {
        View f = getCurrentFocus();
        int i = f == null ? -1 : rail.indexOfChild(f);
        return (code == KeyEvent.KEYCODE_DPAD_UP && i == 0)
                || (code == KeyEvent.KEYCODE_DPAD_DOWN && i == rail.getChildCount() - 1);
    }

    // ---------------------------------------------------------------- hero

    private void hero(Item it, Rules.Row row) {
        if (it == null) {
            kicker.setText("");
            heroTitle.setText("");
            heroSub.setText("");
            heroDesc.setText("");
            heroBar.setVisibility(View.GONE);
            setBackdrop();
            return;
        }
        Rules.App app = model == null ? null : model.app(it.pkg);
        String appLabel = app == null ? "" : app.label;
        if (it.kind == Item.OPEN) {
            kicker.setText(appLabel);
            heroTitle.setText(it.title);
            heroSub.setText("");
            heroDesc.setText("");
            heroBar.setVisibility(View.GONE);
            setBackdrop();
            return;
        }
        kicker.setText(row.continueRow ? appLabel : row.label);
        heroTitle.setText(it.title);
        heroSub.setText(Rules.heroLine(it));
        heroDesc.setText(it.description);
        if (it.kind == Item.CONTINUE && it.progress() >= 0) {
            heroBar.setFraction(it.progress());
            heroBar.setVisibility(View.VISIBLE);
        } else {
            heroBar.setVisibility(View.GONE);
        }
        setBackdrop(it.backdropImage, it.cardImage);
    }

    private void setBackdrop(String... urls) {
        pendingBackdrop = urls;
        ui.removeCallbacks(backdropTask);
        ui.postDelayed(backdropTask, BACKDROP_DELAY);
    }

    private void offerRemove(Item it) {
        if (it.kind != Item.CONTINUE && it.kind != Item.NEXT) return;
        new AlertDialog.Builder(this)
                .setTitle(it.title)
                .setItems(new CharSequence[]{getString(R.string.remove)}, (d, which) -> {
                    Catalog.hide(getApplicationContext(), it);
                    moved = false;
                    model = null;
                    reload();
                })
                .show();
    }

    private Drawable banner(String pkg) {
        if (banners.containsKey(pkg)) return banners.get(pkg);
        Drawable d = null;
        try {
            PackageManager pm = getPackageManager();
            d = pm.getApplicationBanner(pkg);
            if (d == null) d = pm.getApplicationIcon(pkg);
        } catch (PackageManager.NameNotFoundException ignored) {
            // Uninstalled: the card keeps its colour and title.
        }
        banners.put(pkg, d);
        return d;
    }

    // ---------------------------------------------------------------- rows and cards

    /** Scrolls so the row taking focus sits at the top of the list, under the title area. */
    private static final class TopAligned extends LinearLayoutManager {
        TopAligned(Context c) {
            super(c, RecyclerView.VERTICAL, false);
        }

        @Override
        public boolean requestChildRectangleOnScreen(@NonNull RecyclerView parent, @NonNull View child,
                                                     @NonNull Rect rect, boolean immediate,
                                                     boolean focusedChildVisible) {
            int dy = child.getTop() - parent.getPaddingTop();
            if (dy == 0) return false;
            if (immediate) parent.scrollBy(0, dy);
            else parent.smoothScrollBy(0, dy);
            return true;
        }

        /** Keeps the rows just above and below laid out, so Up glides to the row above instead of jumping. */
        @Override
        protected void calculateExtraLayoutSpace(@NonNull RecyclerView.State state, @NonNull int[] extra) {
            extra[0] = getHeight() / 2;
            extra[1] = getHeight() / 2;
        }
    }

    private final class RowsAdapter extends RecyclerView.Adapter<RowHolder> {
        private final List<Rules.Row> list;
        /** Each row's own scroll position, kept while it's off screen. */
        private final Map<Integer, Parcelable> scroll = new HashMap<>();

        RowsAdapter(List<Rules.Row> list) {
            this.list = list;
        }

        @NonNull
        @Override
        public RowHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new RowHolder(getLayoutInflater().inflate(R.layout.row, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull RowHolder h, int position) {
            Rules.Row r = list.get(position);
            h.bound = h.getBindingAdapterPosition();
            h.label.setText(r.label);
            h.cards.setAdapter(new CardsAdapter(r));
            Parcelable s = scroll.remove(h.bound);
            RecyclerView.LayoutManager lm = h.cards.getLayoutManager();
            if (s != null && lm != null) lm.onRestoreInstanceState(s);
        }

        @Override
        public void onViewRecycled(@NonNull RowHolder h) {
            RecyclerView.LayoutManager lm = h.cards.getLayoutManager();
            if (h.bound >= 0 && lm != null) scroll.put(h.bound, lm.onSaveInstanceState());
            h.bound = -1;
        }

        @Override
        public int getItemCount() {
            return list.size();
        }
    }

    private final class RowHolder extends RecyclerView.ViewHolder {
        final TextView label;
        final RecyclerView cards;
        int bound = -1;

        RowHolder(View v) {
            super(v);
            label = v.findViewById(R.id.label);
            cards = v.findViewById(R.id.cards);
            cards.setLayoutManager(new LinearLayoutManager(BrowseActivity.this, RecyclerView.HORIZONTAL, false));
            cards.setRecycledViewPool(cardPool);
            cards.setItemAnimator(null);
        }
    }

    private final class CardsAdapter extends RecyclerView.Adapter<CardHolder> {
        private final Rules.Row row;

        CardsAdapter(Rules.Row row) {
            this.row = row;
        }

        @NonNull
        @Override
        public CardHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new CardHolder(getLayoutInflater().inflate(R.layout.card, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull CardHolder h, int position) {
            h.bind(row.items.get(position), row);
        }

        @Override
        public int getItemCount() {
            return row.items.size();
        }
    }

    private final class CardHolder extends RecyclerView.ViewHolder {
        final View frame;
        final ImageView image, mark;
        final Bar bar;
        final TextView title, sub;
        final GradientDrawable background;
        Item item;
        Rules.Row row;

        CardHolder(View v) {
            super(v);
            frame = v.findViewById(R.id.frame);
            image = v.findViewById(R.id.image);
            mark = v.findViewById(R.id.mark);
            bar = v.findViewById(R.id.bar);
            title = v.findViewById(R.id.title);
            sub = v.findViewById(R.id.sub);
            bar.setRounded(false);
            frame.setClipToOutline(true);
            background = (GradientDrawable) frame.getBackground().mutate();
            v.setOnFocusChangeListener((view, has) -> {
                float s = has ? 1.06f : 1f;
                view.animate().scaleX(s).scaleY(s).setDuration(120).start();
                if (has && item != null) hero(item, row);
            });
            v.setOnClickListener(view -> {
                if (item != null) Launch.open(BrowseActivity.this, item);
            });
            v.setOnLongClickListener(view -> {
                if (item != null) offerRemove(item);
                return true;
            });
        }

        void bind(Item it, Rules.Row r) {
            item = it;
            row = r;
            itemView.setScaleX(itemView.isFocused() ? 1.06f : 1f);
            itemView.setScaleY(itemView.isFocused() ? 1.06f : 1f);
            background.setColor(Apps.colour(it.pkg));
            title.setText(it.title);
            sub.setText(Rules.subline(it));
            bar.setFraction(it.kind == Item.CONTINUE ? it.progress() : -1);
            // Every card on the mixed Continue row leads its small line with its app's mark, drawn at once (no waiting
            // on icons); the artwork itself stays clean.
            Drawable badge = r.continueRow && r.pkg == null ? Badges.forPackage(BrowseActivity.this, it.pkg) : null;
            mark.setVisibility(badge != null ? View.VISIBLE : View.GONE);
            mark.setImageDrawable(badge);
            if (it.kind == Item.OPEN) {
                image.setTag(R.id.poster_key, null);
                image.setScaleType(ImageView.ScaleType.FIT_CENTER);
                image.setImageDrawable(banner(it.pkg));
                image.setAlpha(1f);
            } else {
                image.setScaleType(ImageView.ScaleType.CENTER_CROP);
                posters.load(image, cardWidthPx, it.cardImage, it.backdropImage);
            }
        }
    }
}
