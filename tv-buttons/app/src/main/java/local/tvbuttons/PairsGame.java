package local.tvbuttons;

import java.util.Random;

/**
 * Pairs: 16 cards face down, 8 pictures twice. Turn two over; a match stays up, a miss turns back over (the next card
 * turned, or a short wait, hides them). Every pair found ends the game; fewer tries is better. The rules only, no
 * drawing; plain Java, unit-tested (PairsGameTest).
 */
final class PairsGame {
    static final int COLS = 4, ROWS = 4, CARDS = COLS * ROWS, PAIRS = CARDS / 2;

    enum Result { NOTHING, FIRST, MATCH, MISS, DONE }

    /** The picture on each card, 0..7. */
    final int[] card = new int[CARDS];
    final boolean[] matched = new boolean[CARDS];
    /** The face-up cards not yet matched: the first of a try, and the second of a miss; -1 when none. */
    int first = -1, second = -1;
    /** Tries: pairs of cards turned over. */
    int moves;
    boolean done;
    private final Random random;

    PairsGame(Random random) {
        this.random = random;
        newGame();
    }

    void newGame() {
        for (int i = 0; i < CARDS; i++) {
            card[i] = i / 2;
            matched[i] = false;
        }
        for (int i = CARDS - 1; i > 0; i--) { // Fisher-Yates
            int j = random.nextInt(i + 1), t = card[i];
            card[i] = card[j];
            card[j] = t;
        }
        first = -1;
        second = -1;
        moves = 0;
        done = false;
    }

    boolean faceUp(int c) {
        return matched[c] || c == first || c == second;
    }

    /** Turns the two cards of a miss back over; true when there were any. */
    /** A card turned and not all pairs found. */
    boolean inProgress() {
        return !done && (moves > 0 || first >= 0);
    }

    boolean hideMiss() {
        if (second < 0) return false;
        first = -1;
        second = -1;
        return true;
    }

    Result turn(int c) {
        if (done || c < 0 || c >= CARDS || matched[c]) return Result.NOTHING;
        hideMiss();
        if (c == first) return Result.NOTHING;
        if (first < 0) {
            first = c;
            return Result.FIRST;
        }
        moves++;
        if (card[first] == card[c]) {
            matched[first] = true;
            matched[c] = true;
            first = -1;
            for (boolean m : matched) if (!m) return Result.MATCH;
            done = true;
            return Result.DONE;
        }
        second = c;
        return Result.MISS;
    }

    /** "p1;moves;done;pictures;matched" (a half-turned try isn't kept). */
    String save() {
        StringBuilder b = new StringBuilder("p1;").append(moves).append(';').append(done ? 1 : 0).append(';');
        for (int c : card) b.append(c);
        b.append(';');
        for (boolean m : matched) b.append(m ? '1' : '0');
        return b.toString();
    }

    boolean load(String saved) {
        try {
            String[] p = saved.split(";");
            if (p.length != 5 || !p[0].equals("p1") || p[3].length() != CARDS || p[4].length() != CARDS) {
                throw new IllegalArgumentException();
            }
            int[] count = new int[PAIRS];
            for (int i = 0; i < CARDS; i++) {
                int v = p[3].charAt(i) - '0';
                if (v < 0 || v >= PAIRS) throw new IllegalArgumentException();
                count[v]++;
            }
            for (int k : count) if (k != 2) throw new IllegalArgumentException();
            for (int i = 0; i < CARDS; i++) {
                card[i] = p[3].charAt(i) - '0';
                matched[i] = p[4].charAt(i) == '1';
            }
            moves = Integer.parseInt(p[1]);
            done = p[2].equals("1");
            first = -1;
            second = -1;
            return true;
        } catch (RuntimeException e) {
            newGame();
            return false;
        }
    }
}
