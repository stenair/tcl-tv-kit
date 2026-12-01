package local.tvcontinue;

import java.util.HashMap;
import java.util.Map;

/** The clock for undated lists, as text for SharedPreferences: one "key TAB position TAB time" line per entry. */
final class Store {
    private Store() {
    }

    static String writeClock(Map<String, long[]> clock) {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, long[]> e : clock.entrySet()) {
            sb.append(e.getKey()).append('\t').append(e.getValue()[0]).append('\t').append(e.getValue()[1]).append('\n');
        }
        return sb.toString();
    }

    static Map<String, long[]> readClock(String text) {
        Map<String, long[]> out = new HashMap<>();
        if (text == null) return out;
        for (String line : text.split("\n")) {
            String[] f = line.split("\t");
            if (f.length != 3) continue;
            try {
                out.put(f[0], new long[]{Long.parseLong(f[1]), Long.parseLong(f[2])});
            } catch (NumberFormatException ignored) {
                // A damaged line only loses that entry's date; it's re-stamped on the next read.
            }
        }
        return out;
    }
}
