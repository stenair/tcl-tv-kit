package local.tvbuttons;

import java.util.ArrayDeque;
import java.util.Iterator;
import java.util.Random;

/**
 * Classic Snake on a grid: the rules only, no drawing. Plain Java, unit-tested (SnakeGameTest).
 * Cells are packed as {@code y * cols + x}; the body is head first.
 */
final class SnakeGame {
    static final int UP = 0, RIGHT = 1, DOWN = 2, LEFT = 3;
    private static final int[] DX = {0, 1, 0, -1}, DY = {-1, 0, 1, 0};

    enum Event { NONE, ATE, ATE_GOLD, DIED }

    static final int START_LENGTH = 4;
    /** Milliseconds per step: 150 at the start, 5 faster per fruit, never under 65. */
    static final long START_INTERVAL = 150, MIN_INTERVAL = 65, STEP_FASTER = 5;
    /** A golden fruit: sometimes appears after a fruit is eaten, worth 5, gone after 40 steps (about 5 seconds). */
    static final int GOLD_CHANCE_PERCENT = 15, GOLD_TICKS = 40, GOLD_POINTS = 5;

    final int cols, rows;
    private final Random random;
    final ArrayDeque<Integer> body = new ArrayDeque<>();
    private final ArrayDeque<Integer> turns = new ArrayDeque<>();
    int direction = RIGHT;
    int fruit = -1, gold = -1, goldTicks;
    int score, eaten;
    private int grow;
    /** Before the first arrow the snake waits; after a death it stays dead until reset. */
    boolean started, dead;

    SnakeGame(int cols, int rows, Random random) {
        this.cols = Math.max(START_LENGTH + 2, cols);
        this.rows = Math.max(3, rows);
        this.random = random;
        reset();
    }

    /** A new game: the snake in the middle, facing right, waiting for an arrow. */
    void reset() {
        body.clear();
        turns.clear();
        int y = rows / 2, x = cols / 2;
        for (int i = 0; i < START_LENGTH; i++) body.addLast(cell(x - i, y));
        direction = RIGHT;
        score = 0;
        eaten = 0;
        grow = 0;
        gold = -1;
        goldTicks = 0;
        started = false;
        dead = false;
        fruit = freeCell();
    }

    /** Starts moving in the current direction without an arrow (the restart after a game over). */
    void start() {
        if (!dead) started = true;
    }

    int cell(int x, int y) {
        return y * cols + x;
    }

    int x(int c) {
        return c % cols;
    }

    int y(int c) {
        return c / cols;
    }

    static int opposite(int dir) {
        return (dir + 2) % 4;
    }

    /**
     * An arrow. Queued, two at most, so a quick double turn between steps still counts; a U-turn into the snake's
     * own neck is ignored. Before the first step any arrow starts the game, reversing the snake if it points back.
     */
    void turn(int dir) {
        if (dead || dir < UP || dir > LEFT) return;
        if (!started) {
            started = true;
            if (dir == opposite(direction)) reverse();
            direction = dir;
            turns.clear();
            return;
        }
        int last = turns.isEmpty() ? direction : turns.peekLast();
        if (dir == last || dir == opposite(last)) return;
        if (turns.size() < 2) turns.addLast(dir);
    }

    /** One step. Hitting the edge of the field or the snake's own body ends the game. */
    Event tick() {
        if (dead || !started) return Event.NONE;
        if (!turns.isEmpty()) direction = turns.pollFirst();
        int head = body.peekFirst();
        int nx = x(head) + DX[direction], ny = y(head) + DY[direction];
        if (nx < 0 || ny < 0 || nx >= cols || ny >= rows) {
            dead = true;
            return Event.DIED;
        }
        int next = cell(nx, ny);
        boolean tailLeaves = grow == 0;
        if (body.contains(next) && !(tailLeaves && next == body.peekLast())) {
            dead = true;
            return Event.DIED;
        }
        body.addFirst(next);
        Event event = Event.NONE;
        if (next == fruit) {
            grow++;
            score++;
            eaten++;
            event = Event.ATE;
            fruit = -1;
            if (gold < 0 && random.nextInt(100) < GOLD_CHANCE_PERCENT) {
                gold = freeCell();
                goldTicks = GOLD_TICKS;
            }
            fruit = freeCell();
        } else if (next == gold) {
            grow++;
            score += GOLD_POINTS;
            eaten++;
            event = Event.ATE_GOLD;
            gold = -1;
            goldTicks = 0;
        }
        if (grow > 0) grow--;
        else body.removeLast();
        if (gold >= 0 && --goldTicks <= 0) gold = -1;
        return event;
    }

    long intervalMs() {
        return Math.max(MIN_INTERVAL, START_INTERVAL - STEP_FASTER * eaten);
    }

    /** A random empty cell (not the snake, the fruit or the golden fruit); -1 when the field is full. */
    int freeCell() {
        int total = cols * rows;
        for (int tries = 0; tries < 200; tries++) {
            int c = random.nextInt(total);
            if (isFree(c)) return c;
        }
        for (int c = 0; c < total; c++) if (isFree(c)) return c;
        return -1;
    }

    private boolean isFree(int c) {
        return c != fruit && c != gold && !body.contains(c);
    }

    private void reverse() {
        ArrayDeque<Integer> flipped = new ArrayDeque<>();
        for (Iterator<Integer> it = body.descendingIterator(); it.hasNext(); ) flipped.addLast(it.next());
        body.clear();
        body.addAll(flipped);
    }
}
