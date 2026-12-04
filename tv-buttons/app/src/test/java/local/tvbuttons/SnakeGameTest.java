package local.tvbuttons;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Map;
import java.util.Random;

import org.junit.Test;

public class SnakeGameTest {
    private static SnakeGame game(int cols, int rows) {
        return new SnakeGame(cols, rows, new Random(7));
    }

    @Test
    public void waitsForAnArrowThenMoves() {
        SnakeGame g = game(20, 10);
        g.fruit = g.cell(0, 0);
        int head = g.body.peekFirst();
        assertEquals(SnakeGame.Event.NONE, g.tick());
        assertEquals(head, (int) g.body.peekFirst());
        g.turn(SnakeGame.RIGHT);
        g.tick();
        assertEquals(g.x(head) + 1, g.x(g.body.peekFirst()));
        assertEquals(SnakeGame.START_LENGTH, g.body.size());
    }

    @Test
    public void firstArrowBackwardsReversesTheSnake() {
        SnakeGame g = game(20, 10);
        g.fruit = g.cell(0, 0);
        int tail = g.body.peekLast();
        g.turn(SnakeGame.LEFT);
        g.tick();
        assertEquals(g.x(tail) - 1, g.x(g.body.peekFirst()));
        assertFalse(g.dead);
    }

    @Test
    public void ignoresUTurnsAndQueuesTwoTurns() {
        SnakeGame g = game(20, 10);
        g.fruit = g.cell(0, 0);
        g.turn(SnakeGame.RIGHT);
        g.turn(SnakeGame.LEFT); // into the neck: ignored
        g.tick();
        assertEquals(SnakeGame.RIGHT, g.direction);
        g.turn(SnakeGame.UP);
        g.turn(SnakeGame.LEFT); // a quick double turn: both count, one per step
        g.tick();
        assertEquals(SnakeGame.UP, g.direction);
        g.tick();
        assertEquals(SnakeGame.LEFT, g.direction);
        assertFalse(g.dead);
    }

    @Test
    public void diesAtTheEdge() {
        SnakeGame g = game(10, 5);
        g.fruit = -1; // keep the path clear
        g.turn(SnakeGame.RIGHT);
        SnakeGame.Event last = SnakeGame.Event.NONE;
        for (int i = 0; i < 20 && last != SnakeGame.Event.DIED; i++) last = g.tick();
        assertEquals(SnakeGame.Event.DIED, last);
        assertTrue(g.dead);
        assertEquals(SnakeGame.Event.NONE, g.tick());
    }

    @Test
    public void eatsGrowsScoresAndSpeedsUp() {
        SnakeGame g = game(20, 10);
        int head = g.body.peekFirst();
        g.fruit = g.cell(g.x(head) + 1, g.y(head));
        g.turn(SnakeGame.RIGHT);
        assertEquals(SnakeGame.Event.ATE, g.tick());
        assertEquals(1, g.score);
        assertEquals(SnakeGame.START_LENGTH + 1, g.body.size());
        assertEquals(SnakeGame.START_INTERVAL - SnakeGame.STEP_FASTER, g.intervalMs());
        assertTrue(g.fruit >= 0);
        assertFalse(g.body.contains(g.fruit));
    }

    @Test
    public void goldIsWorthMoreAndExpires() {
        SnakeGame g = game(20, 10);
        int head = g.body.peekFirst();
        g.fruit = g.cell(0, 0);
        g.gold = g.cell(g.x(head) + 1, g.y(head));
        g.goldTicks = 10;
        g.turn(SnakeGame.RIGHT);
        assertEquals(SnakeGame.Event.ATE_GOLD, g.tick());
        assertEquals(SnakeGame.GOLD_POINTS, g.score);
        assertEquals(-1, g.gold);

        g.gold = g.cell(0, g.rows - 1);
        g.goldTicks = 2;
        g.tick();
        g.tick();
        assertEquals(-1, g.gold);
    }

    @Test
    public void runsIntoItself() {
        SnakeGame g = game(20, 10);
        g.fruit = -1;
        // Grow to 6 so a tight loop meets the body.
        for (int i = 0; i < 2; i++) {
            int head = g.body.peekFirst();
            g.fruit = g.cell(g.x(head) + 1, g.y(head));
            g.turn(SnakeGame.RIGHT);
            g.tick();
        }
        g.fruit = -1;
        g.gold = -1;
        g.turn(SnakeGame.UP);
        g.tick();
        g.turn(SnakeGame.LEFT);
        g.tick();
        g.turn(SnakeGame.DOWN);
        assertEquals(SnakeGame.Event.DIED, g.tick());
    }

    @Test
    public void resetAndRestart() {
        SnakeGame g = game(10, 5);
        g.turn(SnakeGame.RIGHT);
        for (int i = 0; i < 20; i++) g.tick();
        assertTrue(g.dead);
        g.reset();
        assertFalse(g.dead);
        assertFalse(g.started);
        assertEquals(0, g.score);
        g.start();
        g.tick();
        assertFalse(g.dead);
    }

    @Test
    public void colourButtonsOverrideTheBaseMappings() {
        Map<String, String> base = Map.of("KEYCODE_PROG_YELLOW", "camera:1", "KEYCODE_PROG_RED", "cameras_ready",
                "4141", "input:x");
        Map<String, String> colours = Map.of("KEYCODE_PROG_YELLOW", "snake", "KEYCODE_PROG_RED", "",
                "KEYCODE_PROG_GREEN", "camera:2");
        Map<String, String> m = Mappings.withColours(base, colours);
        assertEquals("snake", m.get("KEYCODE_PROG_YELLOW"));
        assertFalse(m.containsKey("KEYCODE_PROG_RED"));
        assertEquals("camera:2", m.get("KEYCODE_PROG_GREEN"));
        assertEquals("input:x", m.get("4141"));
    }
}
