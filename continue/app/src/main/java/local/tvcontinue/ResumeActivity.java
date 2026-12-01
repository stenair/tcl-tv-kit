package local.tvcontinue;

import android.app.Activity;
import android.os.Bundle;

import java.util.List;

/**
 * "Resume <title>" from the launcher's tile menu: opens the Continue entry named by the "key" extra (a key the
 * provider gave), or the app itself if that entry has gone. No screen of its own.
 */
public final class ResumeActivity extends Activity {
    static final String EXTRA_KEY = "key";
    static final String EXTRA_PACKAGE = "package";

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        String key = getIntent().getStringExtra(EXTRA_KEY);
        String pkg = getIntent().getStringExtra(EXTRA_PACKAGE);
        Item found = null;
        if (key != null) {
            List<String> order = pkg != null ? List.of(pkg) : Apps.HOME_ORDER;
            for (Item it : Catalog.load(this, order).continueAll) {
                if (key.equals(it.key())) {
                    found = it;
                    break;
                }
            }
        }
        if (found != null) Launch.open(this, found);
        else if (pkg != null) Launch.openApp(this, pkg);
        finish();
    }
}
