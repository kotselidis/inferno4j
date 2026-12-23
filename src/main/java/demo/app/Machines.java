package demo.app;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.function.Consumer;

import demo.app.Level.Line;
import demo.app.Level.Sector;

/** Doors, lifts, floors, and lights: whatever moves by itself once somebody has touched a line. */
final class Machines {

    enum How {
        USE, WALK, SHOOT
    }

    /** What a line does. @param again whether it works more than once. @param key 0 blue, 1 yellow, 2 red, or -1 */
    record Rule(How how, boolean again, String does, float speed, int key) {
    }

    private static final Map<Integer, Rule> RULES = new HashMap<>();

    static {
        // doors that open where they are touched
        rule(1, How.USE, true, "door", 2, -1);
        rule(26, How.USE, true, "door", 2, 0);
        rule(27, How.USE, true, "door", 2, 1);
        rule(28, How.USE, true, "door", 2, 2);
        rule(31, How.USE, false, "open", 2, -1);
        rule(32, How.USE, false, "open", 2, 0);
        rule(33, How.USE, false, "open", 2, 2);
        rule(34, How.USE, false, "open", 2, 1);
        rule(117, How.USE, true, "door", 8, -1);
        rule(118, How.USE, false, "open", 8, -1);
        // doors elsewhere
        for (int n : new int[] {4, 108}) {
            rule(n, How.WALK, false, "far door", n == 4 ? 2 : 8, -1);
        }
        for (int n : new int[] {90, 105}) {
            rule(n, How.WALK, true, "far door", n == 90 ? 2 : 8, -1);
        }
        rule(29, How.USE, false, "far door", 2, -1);
        rule(63, How.USE, true, "far door", 2, -1);
        rule(111, How.USE, false, "far door", 8, -1);
        rule(114, How.USE, true, "far door", 8, -1);
        rule(2, How.WALK, false, "far open", 2, -1);
        rule(86, How.WALK, true, "far open", 2, -1);
        rule(109, How.WALK, false, "far open", 8, -1);
        rule(106, How.WALK, true, "far open", 8, -1);
        rule(103, How.USE, false, "far open", 2, -1);
        rule(61, How.USE, true, "far open", 2, -1);
        rule(112, How.USE, false, "far open", 8, -1);
        rule(115, How.USE, true, "far open", 8, -1);
        rule(46, How.SHOOT, true, "far open", 2, -1);
        rule(133, How.USE, false, "far open", 8, 0);
        rule(99, How.USE, true, "far open", 8, 0);
        rule(135, How.USE, false, "far open", 8, 2);
        rule(134, How.USE, true, "far open", 8, 2);
        rule(137, How.USE, false, "far open", 8, 1);
        rule(136, How.USE, true, "far open", 8, 1);
        rule(3, How.WALK, false, "far close", 2, -1);
        rule(75, How.WALK, true, "far close", 2, -1);
        rule(16, How.WALK, false, "far close", 2, -1);
        rule(110, How.WALK, false, "far close", 8, -1);
        rule(107, How.WALK, true, "far close", 8, -1);
        rule(50, How.USE, false, "far close", 2, -1);
        rule(42, How.USE, true, "far close", 2, -1);
        // lifts
        rule(10, How.WALK, false, "lift", 4, -1);
        rule(88, How.WALK, true, "lift", 4, -1);
        rule(21, How.USE, false, "lift", 4, -1);
        rule(62, How.USE, true, "lift", 4, -1);
        rule(121, How.WALK, false, "lift", 8, -1);
        rule(120, How.WALK, true, "lift", 8, -1);
        rule(122, How.USE, false, "lift", 8, -1);
        rule(123, How.USE, true, "lift", 8, -1);
        rule(53, How.WALK, false, "swing", 1, -1);
        rule(87, How.WALK, true, "swing", 1, -1);
        // floors
        rule(19, How.WALK, false, "floor to highest", 1, -1);
        rule(83, How.WALK, true, "floor to highest", 1, -1);
        rule(102, How.USE, false, "floor to highest", 1, -1);
        rule(45, How.USE, true, "floor to highest", 1, -1);
        rule(36, How.WALK, false, "floor near highest", 4, -1);
        rule(98, How.WALK, true, "floor near highest", 4, -1);
        rule(71, How.USE, false, "floor near highest", 4, -1);
        rule(70, How.USE, true, "floor near highest", 4, -1);
        rule(38, How.WALK, false, "floor to lowest", 1, -1);
        rule(37, How.WALK, false, "floor to lowest", 1, -1);
        rule(82, How.WALK, true, "floor to lowest", 1, -1);
        rule(84, How.WALK, true, "floor to lowest", 1, -1);
        rule(23, How.USE, false, "floor to lowest", 1, -1);
        rule(60, How.USE, true, "floor to lowest", 1, -1);
        rule(119, How.WALK, false, "floor to next", 1, -1);
        rule(128, How.WALK, true, "floor to next", 1, -1);
        rule(18, How.USE, false, "floor to next", 1, -1);
        rule(69, How.USE, true, "floor to next", 1, -1);
        rule(20, How.USE, false, "floor to next", 0.5f, -1);
        rule(68, How.USE, true, "floor to next", 0.5f, -1);
        rule(22, How.WALK, false, "floor to next", 0.5f, -1);
        rule(95, How.WALK, true, "floor to next", 0.5f, -1);
        rule(47, How.SHOOT, false, "floor to next", 0.5f, -1);
        rule(130, How.WALK, false, "floor to next", 4, -1);
        rule(131, How.USE, false, "floor to next", 4, -1);
        rule(5, How.WALK, false, "floor to ceiling", 1, -1);
        rule(91, How.WALK, true, "floor to ceiling", 1, -1);
        rule(101, How.USE, false, "floor to ceiling", 1, -1);
        rule(64, How.USE, true, "floor to ceiling", 1, -1);
        rule(24, How.SHOOT, false, "floor to ceiling", 1, -1);
        rule(58, How.WALK, false, "floor by 24", 1, -1);
        rule(59, How.WALK, false, "floor by 24", 1, -1);
        rule(92, How.WALK, true, "floor by 24", 1, -1);
        rule(15, How.USE, false, "floor by 24", 0.5f, -1);
        rule(66, How.USE, true, "floor by 24", 0.5f, -1);
        rule(14, How.USE, false, "floor by 32", 0.5f, -1);
        rule(67, How.USE, true, "floor by 32", 0.5f, -1);
        rule(8, How.WALK, false, "stairs", 0.5f, -1);
        rule(7, How.USE, false, "stairs", 0.5f, -1);
        rule(40, How.WALK, false, "ceiling to highest", 1, -1);
        // the rest
        rule(35, How.WALK, false, "dark", 0, -1);
        rule(13, How.WALK, false, "bright", 0, -1);
        rule(12, How.WALK, false, "bright", 0, -1);
        rule(39, How.WALK, false, "teleport", 0, -1);
        rule(97, How.WALK, true, "teleport", 0, -1);
        rule(11, How.USE, false, "exit", 0, -1);
        rule(52, How.WALK, false, "exit", 0, -1);
        rule(51, How.USE, false, "secret exit", 0, -1);
        rule(124, How.WALK, false, "secret exit", 0, -1);
    }

    private static void rule(int number, How how, boolean again, String does, float speed, int key) {
        RULES.put(number, new Rule(how, again, does, speed, key));
    }

    static Rule rule(Line line) {
        return RULES.get(line.special);
    }

    /** One moving floor or ceiling. */
    private final class Mover {
        final Sector sector;
        final boolean ceiling;
        final float speed;
        final float[] stops; // one after the other
        final int[] waits; // tics at each
        int next;
        int waiting;

        Mover(Sector sector, boolean ceiling, float speed, float[] stops, int[] waits) {
            this.sector = sector;
            this.ceiling = ceiling;
            this.speed = speed;
            this.stops = stops;
            this.waits = waits;
        }

        /** @return whether it is done */
        boolean tic() {
            if (waiting > 0) {
                if (--waiting == 0) {
                    sound(ceiling ? "DSDORCLS" : "DSPSTART");
                }
                return false;
            }
            float at = ceiling ? sector.ceiling : sector.floor;
            float to = stops[next];
            float now = at < to ? Math.min(at + speed, to) : Math.max(at - speed, to);
            if (ceiling) {
                sector.ceiling = now;
            } else {
                sector.floor = now;
            }
            if (now != at && blocked.test(sector)) {
                if (ceiling && to < at && stops.length > 1) { // a door opens again
                    next = 0;
                }
                if (ceiling) {
                    sector.ceiling = at;
                } else {
                    sector.floor = at;
                }
                return false;
            }
            if (now == to) {
                waiting = waits[next++];
                return next == stops.length;
            }
            return false;
        }

        private void sound(String name) {
            float x = 0;
            float y = 0;
            for (var line : sector.lines) {
                x += (line.x + line.dx / 2) / sector.lines.size();
                y += (line.y + line.dy / 2) / sector.lines.size();
            }
            noise.make(name, x, y);
        }
    }

    interface Noise {
        void make(String name, float x, float y);
    }

    private final Level level;
    private final Noise noise;
    private final java.util.function.Predicate<Sector> blocked;
    private final Consumer<String> says;
    private final Map<Sector, Mover> movers = new HashMap<>();
    private final Map<Sector, int[]> lamps = new HashMap<>(); // bright, dark
    private final Set<Line> used = new HashSet<>();
    private final Random random = new Random(3);
    private int tics;

    /** @param blocked whether something is stuck in a sector. @param says hears what the player should know */
    Machines(Level level, Noise noise, java.util.function.Predicate<Sector> blocked, Consumer<String> says) {
        this.level = level;
        this.noise = noise;
        this.blocked = blocked;
        this.says = says;
        for (var sector : level.sectors) {
            switch (sector.special) {
                case 1, 2, 3, 4, 8, 12, 13, 17 -> lamps.put(sector, new int[] {sector.light, darkest(sector)});
                default -> {
                }
            }
        }
    }

    private int darkest(Sector sector) {
        int least = sector.light;
        for (var other : neighbours(sector)) {
            least = Math.min(least, other.light);
        }
        return least == sector.light ? 0 : least;
    }

    static List<Sector> neighbours(Sector sector) {
        var all = new ArrayList<Sector>();
        for (var line : sector.lines) {
            if (line.back != null) {
                var other = line.front.sector == sector ? line.back.sector : line.front.sector;
                if (other != sector) {
                    all.add(other);
                }
            }
        }
        return all;
    }

    void tic() {
        tics++;
        for (var mover : List.copyOf(movers.values())) {
            if (mover.tic()) {
                movers.remove(mover.sector);
                if (!mover.ceiling) {
                    mover.sound("DSPSTOP");
                }
            }
        }
        lamps.forEach((sector, range) -> {
            switch (sector.special) {
                case 1 -> { // broken
                    if (random.nextInt(sector.light == range[0] ? 40 : 4) == 0) {
                        sector.light = sector.light == range[0] ? range[1] : range[0];
                    }
                }
                case 17 -> sector.light = tics % 4 == 0 ? range[0] - random.nextInt(4) * 16 : sector.light; // fire
                case 8 -> sector.light = range[1] + (int) ((range[0] - range[1]) * Math.abs(tics % 64 - 32) / 32f);
                default -> sector.light = tics % (sector.special == 3 || sector.special == 12 ? 35 : 17) < 5 ? range[0] : range[1];
            }
        });
    }

    /** @return what the game has to do itself: teleport, exit, secret exit; or null */
    String touch(Line line, How how, boolean[] keys, boolean monster) {
        var rule = rule(line);
        if (rule == null || rule.how != how || used.contains(line) || monster && !(line.special == 1 || line.special == 88 || rule.does.equals("teleport"))) {
            return null;
        }
        if (rule.key >= 0 && !keys[rule.key]) {
            says.accept("You need the " + new String[] {"blue", "yellow", "red"}[rule.key] + " key");
            noise.make("DSOOF", line.x + line.dx / 2, line.y + line.dy / 2);
            return null;
        }
        boolean local = rule.does.equals("door") || rule.does.equals("open");
        boolean done = false;
        if (local) {
            done = line.back != null && start(line.back.sector, rule);
        } else if (rule.does.equals("teleport") || rule.does.endsWith("exit")) {
            done = true;
        } else {
            for (var sector : level.sectors) {
                if (sector.tag == line.tag && line.tag != 0) {
                    done |= start(sector, rule);
                }
            }
        }
        if (done) {
            if (how != How.WALK && !local) {
                flip(line);
                noise.make("DSSWTCHN", line.x + line.dx / 2, line.y + line.dy / 2);
            }
            if (!rule.again) {
                used.add(line);
            }
        }
        return done && (rule.does.equals("teleport") || rule.does.endsWith("exit")) ? rule.does : null;
    }

    /** The picture of a switch: on or off. */
    private static void flip(Line line) {
        var side = line.front;
        side.upper = flip(side.upper);
        side.lower = flip(side.lower);
        side.middle = flip(side.middle);
    }

    static String flip(String name) {
        return name.startsWith("SW1") ? "SW2" + name.substring(3) : name.startsWith("SW2") ? "SW1" + name.substring(3) : name;
    }

    /** Lowers all floors with a tag, as at the end of an episode. */
    void lower(int tag) {
        for (var sector : level.sectors) {
            if (sector.tag == tag) {
                start(sector, new Rule(How.WALK, false, "floor to lowest", 1, -1));
            }
        }
    }

    private boolean start(Sector sector, Rule rule) {
        var moving = movers.get(sector);
        if (moving != null) {
            if (rule.does.equals("door") && moving.ceiling && moving.stops.length > 1) { // turn it round
                moving.next = moving.next == 0 || moving.waiting > 0 ? 1 : 0;
                moving.waiting = 0;
                return true;
            }
            return false;
        }
        var around = neighbours(sector);
        float lowCeiling = (float) around.stream().mapToDouble(s -> s.ceiling).min().orElse(sector.ceiling);
        float highCeiling = (float) around.stream().mapToDouble(s -> s.ceiling).max().orElse(sector.ceiling);
        float lowFloor = Math.min(sector.floor, (float) around.stream().mapToDouble(s -> s.floor).min().orElse(sector.floor));
        float highFloor = (float) around.stream().mapToDouble(s -> s.floor).max().orElse(sector.floor);
        float nextFloor = (float) around.stream().mapToDouble(s -> s.floor).filter(f -> f > sector.floor).min().orElse(sector.floor);
        var mover = switch (rule.does) {
            case "door", "far door" -> new Mover(sector, true, rule.speed, new float[] {lowCeiling - 4, sector.floor}, new int[] {150, 0});
            case "open", "far open" -> new Mover(sector, true, rule.speed, new float[] {lowCeiling - 4}, new int[] {0});
            case "far close" -> new Mover(sector, true, rule.speed, new float[] {sector.floor}, new int[] {0});
            case "ceiling to highest" -> new Mover(sector, true, rule.speed, new float[] {highCeiling}, new int[] {0});
            case "lift" -> new Mover(sector, false, rule.speed, new float[] {lowFloor, sector.floor}, new int[] {105, 0});
            case "swing" -> {
                var stops = new float[400];
                var waits = new int[400];
                for (int i = 0; i < stops.length; i++) {
                    stops[i] = i % 2 == 0 ? lowFloor : Math.max(highFloor, sector.floor);
                    waits[i] = 105;
                }
                yield new Mover(sector, false, rule.speed, stops, waits);
            }
            case "floor to highest" -> new Mover(sector, false, rule.speed, new float[] {highFloor}, new int[] {0});
            case "floor near highest" -> new Mover(sector, false, rule.speed, new float[] {highFloor == sector.floor ? highFloor : highFloor + 8}, new int[] {0});
            case "floor to lowest" -> new Mover(sector, false, rule.speed, new float[] {lowFloor}, new int[] {0});
            case "floor to next" -> new Mover(sector, false, rule.speed, new float[] {nextFloor}, new int[] {0});
            case "floor to ceiling" -> new Mover(sector, false, rule.speed, new float[] {Math.min(lowCeiling, sector.ceiling)}, new int[] {0});
            case "floor by 24" -> new Mover(sector, false, rule.speed, new float[] {sector.floor + 24}, new int[] {0});
            case "floor by 32" -> new Mover(sector, false, rule.speed, new float[] {sector.floor + 32}, new int[] {0});
            default -> null;
        };
        if (mover != null) {
            movers.put(sector, mover);
            mover.sound(mover.ceiling ? "DSDOROPN" : "DSPSTART");
            return true;
        }
        switch (rule.does) {
            case "dark" -> sector.light = 35;
            case "bright" -> sector.light = 255;
            case "stairs" -> stairs(sector, rule.speed);
            default -> {
                return false;
            }
        }
        return true;
    }

    /** Each step is 8 higher than the one before, and leads to the next with the same floor. */
    private void stairs(Sector first, float speed) {
        var step = first;
        float height = first.floor;
        var seen = new HashSet<Sector>();
        while (step != null && seen.add(step)) {
            height += 8;
            movers.put(step, new Mover(step, false, speed, new float[] {height}, new int[] {0}));
            Sector next = null;
            for (var line : step.lines) {
                if (line.back != null && line.front.sector == step && !seen.contains(line.back.sector) && line.back.sector.floorFlat.equals(step.floorFlat) && !movers.containsKey(line.back.sector)) {
                    next = line.back.sector;
                    break;
                }
            }
            step = next;
        }
    }
}
