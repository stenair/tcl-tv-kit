package local.tvbuttons;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

/**
 * Merge: a 4 x 4 board of numbered tiles. An arrow slides every tile that way; two equal tiles that meet join into
 * one of double the value (each tile joins once per move), and a new 2 (sometimes a 4) appears. The game ends when no
 * move changes the board. One move can be undone. The rules only, no drawing; plain Java, unit-tested (MergeGameTest).
 * Cells are numbered {@code y * 4 + x}.
 */
final class MergeGame {
    static final int SIZE = 4, CELLS = SIZE * SIZE;
    /** Reaching this tile earns a one-off cheer; play carries on. */
    static final int GOAL = 2048;
    static final int UP = 0, RIGHT = 1, DOWN = 2, LEFT = 3;

    final int[] tiles = new int[CELLS];
    int score;
    /** No move left. */
    boolean over;
    /** The goal tile has been made in this game (the cheer shows once). */
    boolean reached;
    /** True for one move: the one that first made the goal tile. */
    boolean reachedNow;

    // The last move, for the slide animation: {from, to, value before joining}; joined cells; the new tile's cell.
    final List<int[]> slides = new ArrayList<>();
    final boolean[] joined = new boolean[CELLS];
    int spawned = -1;

    private final Random random;
    private final int[] undoTiles = new int[CELLS];
    private int undoScore;
    private boolean canUndo;

    MergeGame(Random random) {
        this.random = random;
        newGame();
    }

    void newGame() {
        Arrays.fill(tiles, 0);
        score = 0;
        over = false;
        reached = false;
        canUndo = false;
        clearLastMove();
        spawn();
        spawn();
        spawned = -1;
    }

    /**
     * Slides every tile towards {@code dir}. Returns false (and changes nothing) when no tile can move that way.
     * Sets {@link #reachedNow} when this move made the goal tile for the first time.
     */
    boolean move(int dir) {
        if (over || dir < UP || dir > LEFT) return false;
        int[] next = new int[CELLS];
        List<int[]> moves = new ArrayList<>();
        boolean[] join = new boolean[CELLS];
        int gained = 0;
        boolean changed = false;
        for (int line = 0; line < SIZE; line++) {
            int[] cells = line(dir, line);
            int write = 0;
            boolean lastJoined = false;
            for (int i = 0; i < SIZE; i++) {
                int from = cells[i], v = tiles[from];
                if (v == 0) continue;
                if (write > 0 && !lastJoined && next[cells[write - 1]] == v) {
                    int to = cells[write - 1];
                    next[to] = v * 2;
                    join[to] = true;
                    gained += v * 2;
                    lastJoined = true;
                    moves.add(new int[]{from, to, v});
                    changed = true;
                } else {
                    int to = cells[write++];
                    next[to] = v;
                    lastJoined = false;
                    moves.add(new int[]{from, to, v});
                    if (to != from) changed = true;
                }
            }
        }
        if (!changed) return false;
        System.arraycopy(tiles, 0, undoTiles, 0, CELLS);
        undoScore = score;
        canUndo = true;
        System.arraycopy(next, 0, tiles, 0, CELLS);
        score += gained;
        slides.clear();
        slides.addAll(moves);
        System.arraycopy(join, 0, joined, 0, CELLS);
        spawn();
        reachedNow = false;
        if (!reached) {
            for (int t : tiles) {
                if (t >= GOAL) {
                    reached = true;
                    reachedNow = true;
                    break;
                }
            }
        }
        over = !canMove();
        return true;
    }

    /** Takes back the last move (once). */
    boolean undo() {
        if (!canUndo) return false;
        System.arraycopy(undoTiles, 0, tiles, 0, CELLS);
        score = undoScore;
        canUndo = false;
        over = false;
        clearLastMove();
        return true;
    }

    /** A move has been made since the new game and it isn't over: a game worth keeping. */
    boolean inProgress() {
        if (over) return false;
        if (score > 0) return true;
        int count = 0;
        for (int v : tiles) if (v != 0) count++;
        return count != 2; // a new game has two tiles; every move adds one
    }

    boolean canUndo() {
        return canUndo;
    }

    int highest() {
        int max = 0;
        for (int t : tiles) max = Math.max(max, t);
        return max;
    }

    boolean canMove() {
        for (int c = 0; c < CELLS; c++) {
            if (tiles[c] == 0) return true;
            int x = c % SIZE, y = c / SIZE;
            if (x + 1 < SIZE && tiles[c + 1] == tiles[c]) return true;
            if (y + 1 < SIZE && tiles[c + SIZE] == tiles[c]) return true;
        }
        return false;
    }

    /** The cells of one row or column, starting at the edge the tiles slide towards. */
    private static int[] line(int dir, int index) {
        int[] cells = new int[SIZE];
        for (int i = 0; i < SIZE; i++) {
            switch (dir) {
                case LEFT: cells[i] = index * SIZE + i; break;
                case RIGHT: cells[i] = index * SIZE + (SIZE - 1 - i); break;
                case UP: cells[i] = i * SIZE + index; break;
                default: cells[i] = (SIZE - 1 - i) * SIZE + index; break;
            }
        }
        return cells;
    }

    private void spawn() {
        int empty = 0;
        for (int t : tiles) if (t == 0) empty++;
        spawned = -1;
        if (empty == 0) return;
        int pick = random.nextInt(empty);
        for (int c = 0; c < CELLS; c++) {
            if (tiles[c] == 0 && pick-- == 0) {
                tiles[c] = random.nextInt(10) == 0 ? 4 : 2;
                spawned = c;
                return;
            }
        }
    }

    private void clearLastMove() {
        slides.clear();
        Arrays.fill(joined, false);
        spawned = -1;
        reachedNow = false;
    }

    /** "m1;score;reached;t0,t1,...,t15": kept between games and restarts (prefs "games"). */
    String save() {
        StringBuilder b = new StringBuilder("m1;").append(score).append(';').append(reached ? 1 : 0).append(';');
        for (int c = 0; c < CELLS; c++) b.append(c == 0 ? "" : ",").append(tiles[c]);
        return b.toString();
    }

    /** Restores {@link #save()}; false (and a new game) when the text isn't a saved board. */
    boolean load(String saved) {
        try {
            String[] parts = saved.split(";");
            if (parts.length != 4 || !parts[0].equals("m1")) throw new IllegalArgumentException();
            String[] t = parts[3].split(",");
            if (t.length != CELLS) throw new IllegalArgumentException();
            int[] read = new int[CELLS];
            boolean any = false;
            for (int c = 0; c < CELLS; c++) {
                read[c] = Integer.parseInt(t[c]);
                if (read[c] < 0 || (read[c] & (read[c] - 1)) != 0 || read[c] == 1) throw new IllegalArgumentException();
                any |= read[c] != 0;
            }
            if (!any) throw new IllegalArgumentException();
            System.arraycopy(read, 0, tiles, 0, CELLS);
            score = Integer.parseInt(parts[1]);
            reached = parts[2].equals("1");
            canUndo = false;
            clearLastMove();
            over = !canMove();
            return true;
        } catch (RuntimeException e) {
            newGame();
            return false;
        }
    }
}
