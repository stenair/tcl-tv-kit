package local.tvcontinue;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.util.Log;
import android.widget.Toast;

/** Opens an entry in its own app, and only in its own app. */
final class Launch {
    private static final int GRANTS = Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION;

    private Launch() {
    }

    static void open(Context c, Item it) {
        if (it.kind == Item.OPEN || it.intentUri.isEmpty()) {
            openApp(c, it.pkg);
            return;
        }
        try {
            Intent in = Intent.parseUri(it.intentUri, Intent.URI_INTENT_SCHEME);
            // Pinned to the entry's app: Netflix publishes plain web links, which otherwise bring up Android's
            // "Open with" chooser; and an entry can never open some other app.
            in.setSelector(null);
            ComponentName cn = in.getComponent();
            if (cn != null && !it.pkg.equals(cn.getPackageName())) in.setComponent(null);
            in.setPackage(it.pkg);
            in.setFlags((in.getFlags() & ~GRANTS) | Intent.FLAG_ACTIVITY_NEW_TASK);
            c.startActivity(in);
        } catch (Exception e) {
            Log.w(TvSource.TAG, "entry link failed for " + it.pkg + ": " + e.getClass().getSimpleName());
            Toast.makeText(c, R.string.open_failed, Toast.LENGTH_SHORT).show();
            openApp(c, it.pkg);
        }
    }

    static void openApp(Context c, String pkg) {
        Intent in = c.getPackageManager().getLeanbackLaunchIntentForPackage(pkg);
        if (in == null) in = c.getPackageManager().getLaunchIntentForPackage(pkg);
        if (in == null) return;
        in.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            c.startActivity(in);
        } catch (RuntimeException e) {
            Log.w(TvSource.TAG, "app launch failed for " + pkg + ": " + e.getClass().getSimpleName());
        }
    }
}
