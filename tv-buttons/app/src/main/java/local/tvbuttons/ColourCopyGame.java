package local.tvbuttons;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Colour copy: the TV lights a sequence of the four colours; repeat it on the remote's colour buttons. Each round adds
 * one colour; a wrong colour ends the game. The score is the number of rounds repeated. The rules only (the timing of
 * the lights is the view's); plain Java, unit-tested (ColourCopyGameTest). Colours are 0 red, 1 green, 2 yellow,
 * 3 blue: the remote's order.
 */
final class ColourCopyGame {
    enum Phase { IDLE, WATCH, INPUT, OVER }

    enum Result { IGNORED, RIGHT, ROUND_DONE, WRONG }

    final List<Integer> sequence = new ArrayList<>();
    Phase phase = Phase.IDLE;
    /** In INPUT: how many of the sequence have been repeated so far. */
    int position;
    /** In OVER: the colour that was due. */
    int missed = -1;
    private final Random random;

    ColourCopyGame(Random random) {
        this.random = random;
    }

    /** A new game: one colour to watch. */
    void start() {
        sequence.clear();
        sequence.add(random.nextInt(4));
        position = 0;
        missed = -1;
        phase = Phase.WATCH;
    }

    /** Back to the start screen, the sequence forgotten. */
    void reset() {
        sequence.clear();
        position = 0;
        missed = -1;
        phase = Phase.IDLE;
    }

    /** A game started and not yet missed. */
    boolean inProgress() {
        return phase == Phase.WATCH || phase == Phase.INPUT;
    }

    /** The lights have shown the whole sequence: the player's turn. */
    void watched() {
        if (phase != Phase.WATCH) return;
        phase = Phase.INPUT;
        position = 0;
    }

    /** Hidden or interrupted mid-round: show the round's sequence again from the start next time. */
    void replay() {
        if (phase == Phase.INPUT) phase = Phase.WATCH;
        position = 0;
    }

    Result press(int colour) {
        if (phase != Phase.INPUT || colour < 0 || colour > 3) return Result.IGNORED;
        int due = sequence.get(position);
        if (colour != due) {
            missed = due;
            phase = Phase.OVER;
            return Result.WRONG;
        }
        position++;
        if (position < sequence.size()) return Result.RIGHT;
        sequence.add(random.nextInt(4));
        position = 0;
        phase = Phase.WATCH;
        return Result.ROUND_DONE;
    }

    /** Rounds repeated in full: the score. */
    int score() {
        return Math.max(0, sequence.size() - 1);
    }

    /** How long each light stays on: quicker as the sequence grows. */
    long onMs() {
        return Math.max(280, 560 - 22L * sequence.size());
    }

    long gapMs() {
        return Math.max(100, 200 - 8L * sequence.size());
    }

    /** "c1;phase;sequence digits" (a round in progress is shown again from its start). */
    String save() {
        Phase p = phase == Phase.INPUT ? Phase.WATCH : phase;
        StringBuilder b = new StringBuilder("c1;").append(p.name()).append(';');
        for (int c : sequence) b.append(c);
        return b.toString();
    }

    boolean load(String saved) {
        try {
            String[] p = saved.split(";", -1);
            if (p.length != 3 || !p[0].equals("c1")) throw new IllegalArgumentException();
            Phase ph = Phase.valueOf(p[1]);
            List<Integer> seq = new ArrayList<>();
            for (int i = 0; i < p[2].length(); i++) {
                int c = p[2].charAt(i) - '0';
                if (c < 0 || c > 3) throw new IllegalArgumentException();
                seq.add(c);
            }
            if (ph != Phase.IDLE && seq.isEmpty()) throw new IllegalArgumentException();
            sequence.clear();
            sequence.addAll(seq);
            phase = ph == Phase.INPUT ? Phase.WATCH : ph;
            position = 0;
            missed = -1;
            return true;
        } catch (RuntimeException e) {
            sequence.clear();
            phase = Phase.IDLE;
            position = 0;
            return false;
        }
    }
}
