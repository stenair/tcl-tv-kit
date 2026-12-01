package local.tvcontinue;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.Binder;
import android.util.Log;

import java.util.Arrays;
import java.util.List;

/**
 * For the launcher's line under an app's name: content://local.tvcontinue/continue gives the newest Continue entry
 * per app. Only apps signed with the same key may read it (local.tvcontinue.permission.READ).
 */
public final class ContinueProvider extends ContentProvider {
    static final String[] COLUMNS = {"package", "title", "line", "progress", "key"};

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) {
        if (!"/continue".equals(uri.getPath())) return null;
        // ?apps=a,b,c: the launcher's own Home order; without it, the kit's default list.
        String apps = uri.getQueryParameter("apps");
        List<String> order = apps == null || apps.trim().isEmpty() ? Apps.HOME_ORDER : Arrays.asList(apps.split(","));
        MatrixCursor out = new MatrixCursor(COLUMNS);
        long id = Binder.clearCallingIdentity();
        try {
            Rules.Model m = Catalog.load(getContext(), order);
            for (Rules.App a : m.apps) {
                if (a.cont.isEmpty()) continue;
                Item it = a.cont.get(0);
                out.addRow(new Object[]{it.pkg, it.title, Rules.heroLine(it), it.progress(), it.key()});
            }
        } catch (RuntimeException e) {
            Log.w(TvSource.TAG, "provider read failed: " + e.getClass().getSimpleName());
        } finally {
            Binder.restoreCallingIdentity(id);
        }
        return out;
    }

    @Override
    public String getType(Uri uri) {
        return "vnd.android.cursor.dir/vnd.local.tvcontinue.item";
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        throw new UnsupportedOperationException("read-only");
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException("read-only");
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException("read-only");
    }
}
