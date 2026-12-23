package demo.app;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Random;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** The game without a GPU. */
class GameTest {

    private static final Game.Input NOTHING = new Game.Input(false, false, false, false, false, false, false, 0, 0, -1);
    private static Wad wad;

    @BeforeAll
    static void read() throws Exception {
        wad = new Wad(Data.freedoom(_ -> { }));
    }

    private static List<String> levels() {
        return wad.names("E").stream().filter(n -> n.matches("E[1-4]M[1-9]")).distinct().sorted().toList();
    }

    @Test
    void allLevelsCanBePlayedAtRandom() {
        assertEquals(36, levels().size());
        for (String name : levels()) {
            var random = new Random(1);
            var game = new Game(new Level(wad, name), 1);
            for (int i = 0; i < 700; i++) {
                game.tic(new Game.Input(random.nextInt(4) > 0, false, false, random.nextInt(6) == 0, random.nextInt(3) == 0, i % 8 == 0, true, (random.nextFloat() - 0.45f) * 0.5f, 0, -1));
                var player = game.player;
                assertNotNull(player.sector, name + " tic " + i + ": the player left the level");
                assertTrue(Float.isFinite(player.x) && player.z >= player.sector.floor - 24, name + " tic " + i);
                game.hear();
            }
        }
    }

    @Test
    void aDoorOpensAndCloses() {
        var level = new Level(wad, "E1M1");
        var line = level.lines.stream().filter(l -> l.special == 1).findFirst().orElseThrow();
        var door = line.back.sector;
        var machines = new Machines(level, (_, _, _) -> { }, _ -> false, _ -> { });
        float closed = door.ceiling;
        machines.touch(line, Machines.How.USE, new boolean[3], false);
        for (int i = 0; i < 100; i++) {
            machines.tic();
        }
        assertTrue(door.ceiling > closed + 40, "open");
        for (int i = 0; i < 300; i++) {
            machines.tic();
        }
        assertEquals(closed, door.ceiling, 1e-3);
    }

    @Test
    void aLockedDoorNeedsItsKey() {
        for (String name : levels()) {
            var level = new Level(wad, name);
            for (var line : level.lines) {
                var rule = Machines.rule(line);
                if (rule != null && rule.key() >= 0 && rule.does().equals("door")) {
                    var said = new StringBuilder();
                    var machines = new Machines(level, (_, _, _) -> { }, _ -> false, said::append);
                    float before = line.back.sector.ceiling;
                    machines.touch(line, Machines.How.USE, new boolean[3], false);
                    machines.tic();
                    assertEquals(before, line.back.sector.ceiling);
                    assertTrue(said.toString().contains("key"));
                    var keys = new boolean[3];
                    keys[rule.key()] = true;
                    machines.touch(line, Machines.How.USE, keys, false);
                    machines.tic();
                    assertTrue(line.back.sector.ceiling > before);
                    return;
                }
            }
        }
        throw new AssertionError("no level has a locked door");
    }

    @Test
    void shotsKillAndMonstersShootBack() {
        var game = new Game(new Level(wad, "E1M2"), 1);
        var monster = game.bodies.stream().filter(b -> b.monster != null).findFirst().orElseThrow();
        game.hurt(monster, game.player, 10_000);
        assertEquals(1, game.kills);
        assertFalse(monster.solid);
        assertTrue(game.bodies.stream().noneMatch(b -> b.doing == Game.Doing.HUNTS), "all look the other way");
        game.tic(new Game.Input(false, false, false, false, true, false, false, 0, 0, -1)); // but they can hear
        for (int i = 0; i < 35 * 60 && game.player.health == 100; i++) {
            game.tic(NOTHING);
        }
        assertTrue(game.player.health < 100, "somebody shoots back");
    }

    @Test
    void thePilotFindsItsWay() {
        int kills = 0;
        int done = 0;
        for (String name : levels().subList(0, 9)) {
            var game = new Game(new Level(wad, name), 0);
            var pilot = new Pilot(game);
            for (int i = 0; i < 35 * 180 && game.player.health > 0 && game.ending == null; i++) {
                game.tic(pilot.input());
                game.hear();
            }
            kills += game.kills;
            done += game.ending == null ? 0 : 1;
        }
        assertTrue(kills > 40, kills + " kills, " + done + " levels done");
    }

    @Test
    void difficultyChangesTheCrowd() {
        assertTrue(new Game(new Level(wad, "E1M2"), 0).monsters < new Game(new Level(wad, "E1M2"), 2).monsters);
    }

    @Test
    void levelsFollowEachOther() {
        assertEquals("E1M2", Arcade.following("E1M1", "exit", levels()));
        assertEquals("E1M9", Arcade.following("E1M3", "secret exit", levels()));
        assertEquals("E1M4", Arcade.following("E1M9", "exit", levels()));
        assertEquals("E2M1", Arcade.following("E1M8", "exit", levels()));
        assertEquals("E1M1", Arcade.following("E4M8", "exit", levels()));
    }
}
