package local.tvbuttons;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Random;

import org.junit.Test;

/** The rules of Merge, Mines, Pairs and Colour copy, and the game targets of the mappings. */
public class GamesTest {

    // ---- Merge ----

    private static MergeGame merge(int... tiles) {
        MergeGame g = new MergeGame(new Random(3));
        System.arraycopy(tiles, 0, g.tiles, 0, MergeGame.CELLS);
        g.over = false;
        return g;
    }

    private static int[] row(MergeGame g, int y) {
        return Arrays.copyOfRange(g.tiles, y * 4, y * 4 + 4);
    }

    @Test
    public void mergeStartsWithTwoTiles() {
        MergeGame g = new MergeGame(new Random(1));
        int n = 0;
        for (int t : g.tiles) if (t != 0) n++;
        assertEquals(2, n);
        assertEquals(0, g.score);
    }

    @Test
    public void mergeJoinsEachTileOncePerMove() {
        MergeGame g = merge(
                2, 2, 2, 2,
                4, 4, 8, 0,
                0, 0, 0, 0,
                0, 0, 0, 2);
        assertTrue(g.move(MergeGame.LEFT));
        assertTrue(g.spawned >= 0);
        g.tiles[g.spawned] = 0; // the new tile can land anywhere empty
        assertArrayEquals(new int[]{4, 4, 0, 0}, row(g, 0)); // not 8: each tile joins once
        assertArrayEquals(new int[]{8, 8, 0, 0}, row(g, 1));
        assertEquals(4 + 4 + 8, g.score);
        assertTrue(g.joined[0] && g.joined[1] && g.joined[4]);
    }

    @Test
    public void mergeSlidesTowardsTheArrow() {
        MergeGame g = merge(
                2, 0, 0, 0,
                0, 0, 0, 0,
                2, 0, 0, 0,
                4, 0, 0, 0);
        assertTrue(g.move(MergeGame.DOWN));
        assertEquals(4, g.tiles[12]); // the 4 stays at the bottom
        assertEquals(4, g.tiles[8]); // the two 2s joined above it
        assertEquals(4, g.score);
    }

    @Test
    public void mergeIgnoresAMoveThatChangesNothing() {
        MergeGame g = merge(
                2, 4, 0, 0,
                0, 0, 0, 0,
                0, 0, 0, 0,
                0, 0, 0, 0);
        int[] before = g.tiles.clone();
        assertFalse(g.move(MergeGame.LEFT));
        assertArrayEquals(before, g.tiles);
        assertFalse(g.canUndo());
    }

    @Test
    public void mergeUndoesOnce() {
        MergeGame g = merge(
                2, 2, 0, 0,
                0, 0, 0, 0,
                0, 0, 0, 0,
                0, 0, 0, 0);
        int[] before = g.tiles.clone();
        assertTrue(g.move(MergeGame.RIGHT));
        assertTrue(g.undo());
        assertArrayEquals(before, g.tiles);
        assertEquals(0, g.score);
        assertFalse(g.undo());
    }

    @Test
    public void mergeEndsWhenNothingCanMove() {
        MergeGame g = merge(
                2, 4, 2, 4,
                4, 2, 4, 2,
                2, 4, 2, 4,
                4, 2, 4, 0);
        assertTrue(g.move(MergeGame.RIGHT)); // fills the last gap; with this seed nothing matches after
        if (!g.canMove()) assertTrue(g.over);
        MergeGame full = merge(
                2, 4, 2, 4,
                4, 2, 4, 2,
                2, 4, 2, 4,
                4, 2, 4, 2);
        assertFalse(full.canMove());
        assertFalse(full.move(MergeGame.LEFT));
    }

    @Test
    public void mergeCheersTheGoalOnce() {
        MergeGame g = merge(
                1024, 1024, 0, 0,
                0, 0, 0, 0,
                0, 0, 0, 0,
                0, 0, 0, 0);
        assertTrue(g.move(MergeGame.LEFT));
        assertTrue(g.reachedNow);
        assertTrue(g.reached);
        assertEquals(2048, g.highest());
        g.move(MergeGame.RIGHT);
        assertFalse(g.reachedNow);
    }

    @Test
    public void mergeSavesAndLoads() {
        MergeGame g = new MergeGame(new Random(5));
        g.move(MergeGame.LEFT);
        g.move(MergeGame.UP);
        String saved = g.save();
        MergeGame h = new MergeGame(new Random(9));
        assertTrue(h.load(saved));
        assertArrayEquals(g.tiles, h.tiles);
        assertEquals(g.score, h.score);
        assertFalse(h.load("rubbish"));
    }

    // ---- Mines ----

    @Test
    public void minesFirstDigIsSafeAndOpensANeighbourhood() {
        for (int seed = 0; seed < 50; seed++) {
            MinesGame g = new MinesGame(9, 9, 10, new Random(seed));
            int middle = g.cell(4, 4);
            MinesGame.Result r = g.dig(middle);
            assertTrue(r == MinesGame.Result.OPENED || r == MinesGame.Result.WON);
            assertFalse(g.mine[middle]);
            assertEquals(0, g.near[middle]); // its neighbours are kept clear, so it opens an area
            int laid = 0;
            for (boolean m : g.mine) if (m) laid++;
            assertEquals(10, laid);
        }
    }

    @Test
    public void minesLosesOnAMineAndWinsWhenAllSafeCellsAreOpen() {
        MinesGame g = new MinesGame(9, 9, 10, new Random(4));
        g.dig(g.cell(0, 0));
        int aMine = -1;
        for (int c = 0; c < g.mine.length; c++) if (g.mine[c]) aMine = c;
        assertTrue(g.toggleFlag(aMine));
        assertEquals(MinesGame.Result.NOTHING, g.dig(aMine)); // a flagged cell can't be dug
        assertTrue(g.toggleFlag(aMine));
        assertEquals(MinesGame.Result.LOST, g.dig(aMine));
        assertTrue(g.lost);
        assertEquals(aMine, g.exploded);

        MinesGame w = new MinesGame(9, 9, 10, new Random(4));
        w.dig(w.cell(0, 0));
        MinesGame.Result last = MinesGame.Result.OPENED;
        for (int c = 0; c < w.mine.length && last != MinesGame.Result.WON; c++) {
            if (!w.mine[c] && !w.open[c]) last = w.dig(c);
        }
        assertEquals(MinesGame.Result.WON, last);
        assertTrue(w.won);
        assertEquals(0, w.flagsLeft()); // every mine flagged on a win
    }

    @Test
    public void minesDigOnASatisfiedNumberOpensItsNeighbours() {
        MinesGame g = new MinesGame(9, 9, 10, new Random(11));
        g.dig(g.cell(4, 4));
        // Find an open number whose mines we can flag, then dig it.
        for (int c = 0; c < g.mine.length; c++) {
            if (!g.open[c] || g.near[c] == 0) continue;
            boolean closedSafe = false;
            for (int n : g.neighbours(c)) if (n >= 0 && !g.open[n] && !g.mine[n]) closedSafe = true;
            if (!closedSafe) continue;
            for (int n : g.neighbours(c)) if (n >= 0 && g.mine[n] && !g.flag[n]) g.toggleFlag(n);
            MinesGame.Result r = g.dig(c);
            assertTrue(r == MinesGame.Result.OPENED || r == MinesGame.Result.WON);
            for (int n : g.neighbours(c)) if (n >= 0 && !g.mine[n]) assertTrue(g.open[n]);
            return;
        }
    }

    @Test
    public void minesSavesAndLoads() {
        MinesGame g = new MinesGame(9, 9, 10, new Random(2));
        g.dig(g.cell(1, 1));
        for (int c = 0; c < g.mine.length; c++) if (!g.open[c]) {
            g.toggleFlag(c);
            break;
        }
        MinesGame h = new MinesGame(9, 9, 10, new Random(8));
        assertTrue(h.load(g.save()));
        assertArrayEquals(g.near, h.near);
        assertTrue(Arrays.equals(g.mine, h.mine) && Arrays.equals(g.open, h.open) && Arrays.equals(g.flag, h.flag));
        assertFalse(new MinesGame(8, 8, 10, new Random(1)).load(g.save())); // another size
    }

    // ---- Pairs ----

    @Test
    public void pairsDealsEightPairs() {
        PairsGame g = new PairsGame(new Random(6));
        int[] count = new int[PairsGame.PAIRS];
        for (int c : g.card) count[c]++;
        for (int k : count) assertEquals(2, k);
    }

    @Test
    public void pairsMatchesMissesAndFinishes() {
        PairsGame g = new PairsGame(new Random(6));
        int a = 0, b = -1, other = -1;
        for (int i = 1; i < PairsGame.CARDS; i++) {
            if (g.card[i] == g.card[a]) b = i;
            else if (other < 0) other = i;
        }
        assertEquals(PairsGame.Result.FIRST, g.turn(a));
        assertEquals(PairsGame.Result.NOTHING, g.turn(a)); // the same card again
        assertEquals(PairsGame.Result.MISS, g.turn(other));
        assertTrue(g.faceUp(a) && g.faceUp(other));
        assertEquals(PairsGame.Result.FIRST, g.turn(a)); // turning a card hides the miss first
        assertFalse(g.faceUp(other));
        assertEquals(PairsGame.Result.MATCH, g.turn(b));
        assertTrue(g.matched[a] && g.matched[b]);
        assertEquals(2, g.moves);

        // Finish it.
        PairsGame.Result last = PairsGame.Result.NOTHING;
        for (int i = 0; i < PairsGame.CARDS; i++) {
            if (g.matched[i]) continue;
            for (int j = i + 1; j < PairsGame.CARDS; j++) {
                if (!g.matched[j] && g.card[j] == g.card[i]) {
                    g.turn(i);
                    last = g.turn(j);
                    break;
                }
            }
        }
        assertEquals(PairsGame.Result.DONE, last);
        assertTrue(g.done);
        assertEquals(PairsGame.Result.NOTHING, g.turn(0));
    }

    @Test
    public void pairsSavesAndLoads() {
        PairsGame g = new PairsGame(new Random(6));
        g.turn(0);
        g.turn(1);
        PairsGame h = new PairsGame(new Random(1));
        assertTrue(h.load(g.save()));
        assertArrayEquals(g.card, h.card);
        assertEquals(g.moves, h.moves);
        assertFalse(h.load("p1;0;0;0000000000000000;0000000000000000")); // not eight pairs
    }

    // ---- Colour copy ----

    @Test
    public void colourCopyGrowsAndEndsOnAWrongColour() {
        ColourCopyGame g = new ColourCopyGame(new Random(12));
        assertEquals(ColourCopyGame.Result.IGNORED, g.press(0)); // not started
        g.start();
        assertEquals(1, g.sequence.size());
        assertEquals(ColourCopyGame.Result.IGNORED, g.press(g.sequence.get(0))); // still watching
        g.watched();
        assertEquals(ColourCopyGame.Result.ROUND_DONE, g.press(g.sequence.get(0)));
        assertEquals(2, g.sequence.size());
        assertEquals(ColourCopyGame.Phase.WATCH, g.phase);
        assertEquals(1, g.score());
        g.watched();
        assertEquals(ColourCopyGame.Result.RIGHT, g.press(g.sequence.get(0)));
        int wrong = (g.sequence.get(1) + 1) % 4;
        assertEquals(ColourCopyGame.Result.WRONG, g.press(wrong));
        assertEquals(ColourCopyGame.Phase.OVER, g.phase);
        assertEquals((int) g.sequence.get(1), g.missed);
        assertEquals(1, g.score());
        assertTrue(g.onMs() >= 280 && g.gapMs() >= 100);
    }

    @Test
    public void colourCopyReplaysAnInterruptedRound() {
        ColourCopyGame g = new ColourCopyGame(new Random(12));
        g.start();
        g.watched();
        g.press(g.sequence.get(0));
        g.watched();
        g.press(g.sequence.get(0));
        g.replay();
        assertEquals(ColourCopyGame.Phase.WATCH, g.phase);
        assertEquals(0, g.position);
        ColourCopyGame h = new ColourCopyGame(new Random(1));
        assertTrue(h.load(g.save()));
        assertEquals(g.sequence, h.sequence);
        assertEquals(ColourCopyGame.Phase.WATCH, h.phase);
        assertFalse(h.load("c1;WATCH;"));
    }

    // ---- Under way (the picker's dot; hold OK there for a new game) ----

    @Test
    public void gamesKnowWhenOneIsUnderWay() {
        MergeGame m = new MergeGame(new Random(4));
        assertFalse(m.inProgress());
        boolean moved = false;
        for (int dir = 0; dir < 4 && !moved; dir++) moved = m.move(dir);
        assertTrue(moved);
        assertTrue(m.inProgress());
        assertTrue(m.undo());
        assertFalse(m.inProgress()); // back to the two starting tiles
        m.move(MergeGame.LEFT);
        m.move(MergeGame.RIGHT);
        m.over = true;
        assertFalse(m.inProgress());
        m.newGame();
        assertFalse(m.inProgress());

        MinesGame n = new MinesGame(9, 9, 10, new Random(2));
        assertFalse(n.inProgress());
        assertTrue(n.toggleFlag(0));
        assertTrue(n.inProgress()); // a flag before the first dig counts
        assertTrue(n.toggleFlag(0));
        assertFalse(n.inProgress());
        n.dig(40);
        assertTrue(n.placed);
        assertEquals(!n.won, n.inProgress());
        n.lost = true;
        assertFalse(n.inProgress());
        n.newGame();
        assertFalse(n.inProgress());

        PairsGame p = new PairsGame(new Random(6));
        assertFalse(p.inProgress());
        p.turn(0);
        assertTrue(p.inProgress()); // one card up
        p.newGame();
        assertFalse(p.inProgress());
        p.moves = 3;
        assertTrue(p.inProgress());
        p.done = true;
        assertFalse(p.inProgress());

        ColourCopyGame c = new ColourCopyGame(new Random(8));
        assertFalse(c.inProgress());
        c.start();
        assertTrue(c.inProgress());
        c.watched();
        assertTrue(c.inProgress());
        c.press((c.sequence.get(0) + 1) % 4); // wrong
        assertEquals(ColourCopyGame.Phase.OVER, c.phase);
        assertFalse(c.inProgress());
        c.start();
        c.reset();
        assertEquals(ColourCopyGame.Phase.IDLE, c.phase);
        assertTrue(c.sequence.isEmpty());
        assertFalse(c.inProgress());
        ColourCopyGame d = new ColourCopyGame(new Random(8));
        d.start();
        assertTrue(d.load(c.save())); // a reset game is kept as the start screen
        assertEquals(ColourCopyGame.Phase.IDLE, d.phase);
    }

    // ---- Mappings ----

    @Test
    public void gameTargets() {
        assertTrue(Mappings.isGameTarget("games"));
        assertTrue(Mappings.isGameTarget("snake"));
        assertTrue(Mappings.isGameTarget("game:mines"));
        assertFalse(Mappings.isGameTarget("camera:1"));
        assertNull(Mappings.gameId("games"));
        assertEquals("snake", Mappings.gameId("snake"));
        assertEquals("merge", Mappings.gameId("game:merge"));
        assertEquals("game:snake", Mappings.normalise("snake"));
        assertEquals("camera:2", Mappings.normalise("camera:2"));
        assertEquals(2, Mappings.colourIndex("KEYCODE_PROG_YELLOW"));
        assertEquals(-1, Mappings.colourIndex("4141"));
    }
}
