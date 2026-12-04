package local.tvbuttons;

import android.app.Activity;
import android.content.SharedPreferences;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/**
 * TV Buttons' screen (App Library → TV Buttons):
 * <ul>
 * <li>Colour buttons: what red, green, yellow and blue do (nothing, a camera, all cameras in turn, instant cameras on
 * or off, the game picker, a game). Left/Right or OK change a button, and it works at once (prefs "buttons", over the
 * built-in list).</li>
 * <li>Games: on or off, and the records.</li>
 * <li>Cameras: the recorder login, typed once with the remote, and a name for each recorder channel, each with Try.</li>
 * </ul>
 * The login stays in this app's private storage (other apps and the debugging shell can't read it) and is never logged.
 */
public final class CameraSetupActivity extends Activity {
    /** Recorder channels always offered, even before any button shows them. */
    private static final int SLOTS = 4;
    private static final int[] DOTS = {0xFFFF453A, 0xFF32D74B, 0xFFFFD60A, 0xFF0A84FF};
    private static final int[] COLOUR_NAMES = {R.string.colour_red, R.string.colour_green, R.string.colour_yellow,
            R.string.colour_blue};

    private EditText host, user, pass;
    private TextView state, gamesNote;
    private Switch gamesSwitch;
    private final List<Integer> channels = new ArrayList<>();
    private final List<EditText> names = new ArrayList<>();
    private final List<TextView> nameLabels = new ArrayList<>();
    private final List<View> buttonRows = new ArrayList<>();
    /** The target each colour button has now, in Mappings.COLOUR_KEYS order; "" is nothing. */
    private final String[] current = new String[Mappings.COLOUR_KEYS.length];
    /** {target, label} for every job a colour button can have. */
    private final List<String[]> options = new ArrayList<>();

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        setContentView(R.layout.camera_setup);
        host = findViewById(R.id.camera_host);
        user = findViewById(R.id.camera_user);
        pass = findViewById(R.id.camera_pass);
        state = findViewById(R.id.camera_state);
        gamesNote = findViewById(R.id.games_note);
        gamesSwitch = findViewById(R.id.games_on);

        SharedPreferences p = cameraPrefs();
        host.setText(p.getString("host", ""));
        user.setText(p.getString("user", ""));
        pass.setText(p.getString("pass", ""));

        Map<String, String> mappings = mappings();
        TreeSet<Integer> all = new TreeSet<>(Mappings.allCameras(mappings));
        for (int ch = 1; ch <= SLOTS; ch++) all.add(ch);
        channels.addAll(all);
        for (int i = 0; i < Mappings.COLOUR_KEYS.length; i++) {
            String t = mappings.get(Mappings.COLOUR_KEYS[i]);
            current[i] = t == null ? "" : Mappings.normalise(t);
        }

        // Colour buttons.
        LinearLayout buttons = findViewById(R.id.button_rows);
        LayoutInflater inflater = getLayoutInflater();
        for (int i = 0; i < Mappings.COLOUR_KEYS.length; i++) {
            View row = inflater.inflate(R.layout.choice_row, buttons, false);
            GradientDrawable dot = new GradientDrawable();
            dot.setShape(GradientDrawable.OVAL);
            dot.setColor(DOTS[i]);
            row.findViewById(R.id.choice_dot).setBackground(dot);
            ((TextView) row.findViewById(R.id.choice_name)).setText(COLOUR_NAMES[i]);
            int index = i;
            row.setOnKeyListener((v, code, e) -> {
                boolean down = e.getAction() == KeyEvent.ACTION_DOWN;
                switch (code) {
                    case KeyEvent.KEYCODE_DPAD_LEFT:
                        if (down) cycle(index, -1);
                        return true;
                    case KeyEvent.KEYCODE_DPAD_RIGHT:
                        if (down) cycle(index, 1);
                        return true;
                    case KeyEvent.KEYCODE_DPAD_CENTER:
                    case KeyEvent.KEYCODE_ENTER:
                    case KeyEvent.KEYCODE_NUMPAD_ENTER:
                        if (!down) cycle(index, 1);
                        return true;
                    default:
                        return false;
                }
            });
            buttonRows.add(row);
            buttons.addView(row);
        }

        // Games.
        gamesSwitch.setChecked(Mappings.gamesOn(this));
        gamesSwitch.setOnCheckedChangeListener((b, on) -> {
            getSharedPreferences(Mappings.BUTTON_PREFS, MODE_PRIVATE).edit().putBoolean(Mappings.PREF_GAMES_ON, on)
                    .apply();
            ButtonService s = ButtonService.running();
            if (!on && s != null) s.closeGames();
            refreshButtons();
            showState(getString(on ? R.string.games_on : R.string.games_off));
        });

        // Cameras: one row per recorder channel.
        LinearLayout rows = findViewById(R.id.camera_rows);
        for (int ch : channels) {
            View row = inflater.inflate(R.layout.camera_row, rows, false);
            EditText name = row.findViewById(R.id.camera_row_name);
            name.setText(p.getString("name" + ch, ""));
            name.setHint(getString(R.string.camera_name_hint, ch));
            Button tryIt = row.findViewById(R.id.camera_row_try);
            tryIt.setOnClickListener(v -> save(ch));
            nameLabels.add(row.findViewById(R.id.camera_row_label));
            names.add(name);
            rows.addView(row);
        }

        Switch ready = findViewById(R.id.camera_ready);
        ready.setChecked(p.getBoolean(CameraOverlay.PREF_READY, false));
        ready.setOnCheckedChangeListener((b, on) -> {
            cameraPrefs().edit().putBoolean(CameraOverlay.PREF_READY, on).apply();
            ButtonService s2 = ButtonService.running();
            if (s2 != null) s2.applyReady();
            showState(getString(on ? R.string.camera_ready_on : R.string.camera_ready_off));
        });

        findViewById(R.id.camera_save).setOnClickListener(v -> save(0));
        ((TextView) findViewById(R.id.camera_source)).setText(Mappings.fromFile(this)
                ? R.string.camera_source_file : R.string.camera_source_builtin);
        refreshButtons();
        buttonRows.get(0).requestFocus();
        showState(null);
    }

    @Override
    protected void onPause() {
        super.onPause();
        ButtonService s = ButtonService.running();
        if (s != null) s.closeCamera(); // a preview never outlives this screen
    }

    private SharedPreferences cameraPrefs() {
        return getSharedPreferences(CameraOverlay.PREFS, MODE_PRIVATE);
    }

    private Map<String, String> mappings() {
        ButtonService s = ButtonService.running();
        return s != null ? s.mappings() : Mappings.load(this);
    }

    /** A colour button's next (dir 1) or previous (dir -1) job: saved and in force at once. */
    private void cycle(int index, int dir) {
        int at = indexOf(current[index]);
        if (at < 0) at = 0;
        int next = (at + dir + options.size()) % options.size();
        String[] choice = options.get(next);
        current[index] = choice[0];
        getSharedPreferences(Mappings.BUTTON_PREFS, MODE_PRIVATE).edit()
                .putString(Mappings.COLOUR_KEYS[index], choice[0]).apply();
        ButtonService s = ButtonService.running();
        if (s != null) s.reloadMappings();
        refreshButtons();
        showState(getString(R.string.button_set, getString(COLOUR_NAMES[index]), choice[1]));
    }

    private int indexOf(String target) {
        for (int i = 0; i < options.size(); i++) if (options.get(i)[0].equals(target)) return i;
        return -1;
    }

    /** Rebuilds the job list (camera names may have changed) and redraws the rows, camera labels and games note. */
    private void refreshButtons() {
        options.clear();
        options.add(new String[]{"", getString(R.string.choice_nothing)});
        Map<String, String> effective = Mappings.withColours(Mappings.base(this), Mappings.colours(this));
        List<Integer> mapped = Mappings.allCameras(effective);
        List<String> inTurn = new ArrayList<>();
        for (int ch : channels) {
            String name = cameraPrefs().getString("name" + ch, "");
            options.add(new String[]{"camera:" + ch, name.isEmpty() ? getString(R.string.choice_camera, ch)
                    : getString(R.string.choice_camera_named, ch, name)});
            if (!name.isEmpty() || mapped.contains(ch)) inTurn.add(String.valueOf(ch));
        }
        if (inTurn.size() >= 2) {
            options.add(new String[]{"camera:" + TextUtils.join(",", inTurn), getString(R.string.choice_cameras_in_turn)});
        }
        options.add(new String[]{"cameras_ready", getString(R.string.choice_ready)});
        boolean gamesOn = Mappings.gamesOn(this);
        String picker = getString(R.string.choice_picker);
        options.add(new String[]{Mappings.GAMES, gamesOn ? picker : getString(R.string.choice_game_off, picker)});
        for (String id : Mappings.GAME_IDS) {
            String name = GameOverlay.name(this, id);
            options.add(new String[]{"game:" + id, gamesOn ? name : getString(R.string.choice_game_off, name)});
        }
        for (String t : current) {
            if (!t.isEmpty() && indexOf(t) < 0) options.add(new String[]{t, getString(R.string.choice_other, t)});
        }

        boolean gameMapped = false;
        for (int i = 0; i < buttonRows.size(); i++) {
            int at = indexOf(current[i]);
            String label = at >= 0 ? options.get(at)[1] : current[i];
            ((TextView) buttonRows.get(i).findViewById(R.id.choice_value)).setText("‹   " + label + "   ›");
            if (Mappings.isGameTarget(current[i])) gameMapped = true;
        }
        for (int i = 0; i < channels.size(); i++) {
            String button = Mappings.buttonForCamera(effective, channels.get(i));
            nameLabels.get(i).setText(getString(R.string.camera_name_label, channels.get(i), button != null
                    ? getString(R.string.camera_on_button, button) : getString(R.string.camera_on_no_button)));
        }
        String records = GameOverlay.records(this);
        String note = gameMapped ? getString(R.string.games_note) : getString(R.string.games_note_unmapped);
        gamesNote.setText(records.isEmpty() ? note : note + "\n" + getString(R.string.games_records, records));
    }

    /** Saves the camera form; with a camera number, also shows that camera's overlay as a preview. */
    private void save(int previewCamera) {
        String h = host.getText().toString().trim();
        if (h.isEmpty()) {
            showState(getString(R.string.camera_need_host));
            return;
        }
        SharedPreferences.Editor e = cameraPrefs().edit()
                .putString("host", h)
                .putString("user", user.getText().toString().trim())
                .putString("pass", pass.getText().toString());
        for (int i = 0; i < channels.size(); i++) {
            e.putString("name" + channels.get(i), names.get(i).getText().toString().trim());
        }
        e.apply();
        refreshButtons(); // the colour buttons show the new names
        ButtonService s = ButtonService.running();
        if (s == null) {
            showState(getString(R.string.camera_no_service));
            return;
        }
        if (previewCamera == 0) {
            showState(getString(R.string.camera_saved));
        } else {
            showState(getString(R.string.camera_previewing));
            s.showCamera(previewCamera);
        }
    }

    private void showState(String message) {
        if (message != null) {
            state.setText(message);
        } else if (ButtonService.running() == null) {
            state.setText(R.string.camera_no_service);
        } else {
            state.setText("");
        }
    }
}
