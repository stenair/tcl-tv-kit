package local.tvbuttons;

import java.util.ArrayDeque;
import java.util.Random;

/**
 * Mines: a grid hiding some mines. Digging a cell shows how many of its eight neighbours are mines; a cell with none
 * opens its neighbours too. Digging a mine loses; opening every safe cell wins. A flag marks a suspected mine (and
 * can't be dug by mistake); digging an open number whose flags are all placed opens the rest of its neighbours. The
 * first dig is always safe: the mines are laid after it, away from it. The rules only, no drawing; plain Java,
 * unit-tested (MinesGameTest). Cells are numbered {@code y * cols + x}.
 */
final class MinesGame {
    enum Result { NOTHING, OPENED, LOST, WON }

    final int cols, rows, mines;
    final boolean[] mine, open, flag;
    final int[] near;
    /** The mines are laid at the first dig. */
    boolean placed;
    boolean lost, won;
    /** The mine that was dug; -1 when none. */
    int exploded = -1;
    private final Random random;

    MinesGame(int cols, int rows, int mines, Random random) {
        this.cols = cols;
        this.rows = rows;
        this.mines = Math.min(mines, cols * rows - 1);
        this.random = random;
        int n = cols * rows;
        mine = new boolean[n];
        open = new boolean[n];
        flag = new boolean[n];
        near = new int[n];
        newGame();
    }

    void newGame() {
        for (int c = 0; c < mine.length; c++) {
            mine[c] = false;
            open[c] = false;
            flag[c] = false;
            near[c] = 0;
        }
        placed = false;
        lost = false;
        won = false;
        exploded = -1;
    }

    /** Dug or flagged, and neither lost nor won. */
    boolean inProgress() {
        if (lost || won) return false;
        if (placed) return true;
        for (boolean f : flag) if (f) return true;
        return false;
    }

    boolean over() {
        return lost || won;
    }

    int x(int c) {
        return c % cols;
    }

    int y(int c) {
        return c / cols;
    }

    int cell(int x, int y) {
        return y * cols + x;
    }

    /** Digs a cell: opens it (and its quiet neighbourhood), or, on an open number, opens its unflagged neighbours. */
    Result dig(int c) {
        if (over() || c < 0 || c >= mine.length || flag[c]) return Result.NOTHING;
        if (!placed) place(c);
        if (open[c]) return chord(c);
        if (mine[c]) return lose(c);
        flood(c);
        return checkWon();
    }

    /** Flags or unflags a closed cell. False when it can't be flagged (open, or the game is over). */
    boolean toggleFlag(int c) {
        if (over() || c < 0 || c >= mine.length || open[c]) return false;
        flag[c] = !flag[c];
        return true;
    }

    int flagsLeft() {
        int f = 0;
        for (boolean b : flag) if (b) f++;
        return mines - f;
    }

    private Result chord(int c) {
        if (near[c] == 0) return Result.NOTHING;
        int flags = 0;
        for (int n : neighbours(c)) if (n >= 0 && flag[n]) flags++;
        if (flags != near[c]) return Result.NOTHING;
        boolean any = false;
        for (int n : neighbours(c)) {
            if (n < 0 || open[n] || flag[n]) continue;
            if (mine[n]) return lose(n);
            flood(n);
            any = true;
        }
        return any ? checkWon() : Result.NOTHING;
    }

    private Result lose(int c) {
        lost = true;
        exploded = c;
        open[c] = true;
        return Result.LOST;
    }

    private Result checkWon() {
        int closedSafe = 0;
        for (int c = 0; c < mine.length; c++) if (!open[c] && !mine[c]) closedSafe++;
        if (closedSafe > 0) return Result.OPENED;
        won = true;
        for (int c = 0; c < mine.length; c++) if (mine[c]) flag[c] = true;
        return Result.WON;
    }

    private void flood(int start) {
        ArrayDeque<Integer> todo = new ArrayDeque<>();
        todo.add(start);
        while (!todo.isEmpty()) {
            int c = todo.poll();
            if (open[c] || mine[c]) continue;
            open[c] = true;
            flag[c] = false;
            if (near[c] != 0) continue;
            for (int n : neighbours(c)) if (n >= 0 && !open[n]) todo.add(n);
        }
    }

    /** Lays the mines anywhere but the first dig and (room permitting) its neighbours. */
    private void place(int first) {
        boolean[] keepClear = new boolean[mine.length];
        keepClear[first] = true;
        if (mine.length - 9 >= mines) for (int n : neighbours(first)) if (n >= 0) keepClear[n] = true;
        int laid = 0;
        while (laid < mines) {
            int c = random.nextInt(mine.length);
            if (keepClear[c] || mine[c]) continue;
            mine[c] = true;
            laid++;
        }
        placed = true;
        count();
    }

    private void count() {
        for (int c = 0; c < mine.length; c++) {
            int k = 0;
            for (int n : neighbours(c)) if (n >= 0 && mine[n]) k++;
            near[c] = k;
        }
    }

    /** The eight neighbours of a cell; -1 for those off the grid. */
    int[] neighbours(int c) {
        int[] out = new int[8];
        int x = x(c), y = y(c), i = 0;
        for (int dy = -1; dy <= 1; dy++) {
            for (int dx = -1; dx <= 1; dx++) {
                if (dx == 0 && dy == 0) continue;
                int nx = x + dx, ny = y + dy;
                out[i++] = nx < 0 || ny < 0 || nx >= cols || ny >= rows ? -1 : cell(nx, ny);
            }
        }
        return out;
    }

    /** "n1;cols;rows;mines;placed;lost;won;exploded;cells", one hex digit a cell: mine 1, open 2, flag 4. */
    String save() {
        StringBuilder b = new StringBuilder("n1;").append(cols).append(';').append(rows).append(';').append(mines)
                .append(';').append(placed ? 1 : 0).append(';').append(lost ? 1 : 0).append(';').append(won ? 1 : 0)
                .append(';').append(exploded).append(';');
        for (int c = 0; c < mine.length; c++) {
            b.append(Character.forDigit((mine[c] ? 1 : 0) | (open[c] ? 2 : 0) | (flag[c] ? 4 : 0), 16));
        }
        return b.toString();
    }

    /** Restores {@link #save()} for a grid of this size; false (and a new game) otherwise. */
    boolean load(String saved) {
        try {
            String[] p = saved.split(";");
            if (p.length != 9 || !p[0].equals("n1") || Integer.parseInt(p[1]) != cols
                    || Integer.parseInt(p[2]) != rows || Integer.parseInt(p[3]) != mines
                    || p[8].length() != mine.length) {
                throw new IllegalArgumentException();
            }
            int laid = 0;
            for (int c = 0; c < mine.length; c++) {
                int v = Character.digit(p[8].charAt(c), 16);
                if (v < 0 || v > 7) throw new IllegalArgumentException();
                mine[c] = (v & 1) != 0;
                open[c] = (v & 2) != 0;
                flag[c] = (v & 4) != 0;
                if (mine[c]) laid++;
            }
            placed = p[4].equals("1");
            if (placed != (laid == mines)) throw new IllegalArgumentException();
            lost = p[5].equals("1");
            won = p[6].equals("1");
            exploded = Integer.parseInt(p[7]);
            count();
            return true;
        } catch (RuntimeException e) {
            newGame();
            return false;
        }
    }
}
