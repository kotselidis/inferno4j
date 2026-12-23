package demo.app;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import demo.app.Kinds.Attack;
import demo.app.Kinds.Monster;
import demo.app.Level.Line;
import demo.app.Level.Sector;

/** The game: 35 tics a second, on the CPU. Everything that is seen of it, {@link Trace} draws. */
final class Game {

    static final int TICS = 35; // a second
    private static final float STEP = 24; // that one can climb
    private static final float EYES = 41;
    private static final float TALL = 56;

    enum Doing {
        STANDS, HUNTS, ATTACKS, SUFFERS, DIES, FLIES, BURSTS, LIES
    }

    /** Anything that is not a wall. */
    final class Body {
        float x;
        float y;
        float z;
        float wasX;
        float wasY;
        float wasZ;
        float angle;
        float radius;
        float height;
        float vx;
        float vy;
        float vz;
        int health;
        boolean solid;
        boolean hangs;
        Doing doing = Doing.STANDS;
        int since; // tics
        Monster monster;
        Kinds.Decor decor;
        Kinds.Item item;
        String sprite;
        String frames;
        float[] light;
        Body owner; // of a ball
        int damage;
        int heading = -1; // one of eight directions
        int keep; // tics with this heading
        int rest; // tics until it may attack again
        boolean deaf;
        boolean barrel;
        boolean floats;
        Sector sector;

        Body(float x, float y) {
            place(x, y);
        }

        void place(float toX, float toY) {
            x = wasX = toX;
            y = wasY = toY;
            sector = level.at(x, y);
            z = wasZ = sector == null ? 0 : sector.floor;
        }

        boolean shootable() {
            return solid && health > 0 && (monster != null || barrel || this == player);
        }
    }

    /** @param damage of one bullet, times 1 to 3 (or as the launcher has it) */
    private record Weapon(String name, String ready, String fires, String flash, int tics, String ammo, int bullets, float spread, String sound) {
    }

    private static final Weapon[] WEAPONS = {
            new Weapon("Chainsaw", "SAWGC", "SAWGAB", "", 4, null, 0, 0, "DSSAWHIT"),
            new Weapon("Pistol", "PISGA", "PISGBCB", "PISFA", 5, "bullets", 1, 0.02f, "DSPISTOL"),
            new Weapon("Shotgun", "SHTGA", "SHTGABCDCBA", "SHTFAB", 5, "shells", 7, 0.09f, "DSSHOTGN"),
            new Weapon("Chaingun", "CHGGA", "CHGGAB", "CHGFAB", 4, "bullets", 1, 0.05f, "DSPISTOL"),
            new Weapon("Rocket launcher", "MISGA", "MISGBB", "MISFABCD", 9, "rockets", 0, 0, "DSRLAUNC"),
            new Weapon("Plasma gun", "PLSGA", "PLSGA", "PLSFAB", 3, "cells", 0, 0, "DSPLASMA")};

    /** What the page has sent: what is held down, and how far the mouse went since. */
    record Input(boolean forward, boolean back, boolean left, boolean right, boolean fire, boolean use, boolean run, float turn, float pitch, int weapon) {
    }

    record Sound(String name, float loud, float side) {
    }

    final Level level;
    private final int skill;
    final Machines machines;
    final List<Body> bodies = new ArrayList<>();
    final Body player;
    final Map<String, Integer> ammo = new HashMap<>(Map.of("bullets", 50, "shells", 0, "rockets", 0, "cells", 0));
    final boolean[] keys = new boolean[3];
    final boolean[] has = {false, true, false, false, false, false};
    int armour;
    int weapon = 1;
    float pitch;
    float bob;
    float eyes = EYES;
    int kills;
    int monsters;
    int items;
    int allItems;
    int secrets;
    int allSecrets;
    int tics;
    int hurt; // how red the page is
    int glad; // how bright
    int suit;
    String message = "";
    int messageTics;
    String ending; // "exit" or "secret exit"
    private int firing = -1;
    private boolean used;
    private final List<Sound> sounds = new ArrayList<>();
    private final Random random = new Random(7);
    private final Set<Sector> alarmed = new HashSet<>();

    /** @param skill 0 easy, 1 medium, 2 hard */
    Game(Level level, int skill) {
        this.level = level;
        this.skill = skill;
        machines = new Machines(level, this::noise, this::stuck, this::say);
        Body me = null;
        for (var thing : level.things) {
            if ((thing.flags() & 16) != 0 || (thing.flags() & 1 << skill) == 0 && thing.type() > 4 || level.at(thing.x(), thing.y()) == null) {
                continue; // for several players, or for other levels of skill
            }
            if (thing.type() == 1) {
                me = new Body(thing.x(), thing.y());
                me.angle = thing.angle();
                me.radius = 16;
                me.height = TALL;
                me.health = 100;
                me.solid = true;
            } else if (thing.type() == 14) { // where teleporters lead
                var body = new Body(thing.x(), thing.y());
                body.angle = thing.angle();
                body.doing = Doing.LIES;
                bodies.add(body);
            } else {
                spawn(thing);
            }
        }
        if (me == null) {
            throw new IllegalArgumentException(level.name + " has no start");
        }
        player = me;
        allSecrets = (int) level.sectors.stream().filter(s -> s.special == 9).count();
    }

    /** What one takes along to the next level. */
    void carry(Game last) {
        player.health = Math.max(last.player.health, 1);
        armour = last.armour;
        ammo.putAll(last.ammo);
        System.arraycopy(last.has, 0, has, 0, has.length);
        weapon = last.weapon;
    }

    private void spawn(Level.Thing thing) {
        var body = new Body(thing.x(), thing.y());
        body.angle = thing.angle();
        if (Kinds.MONSTERS.get(thing.type()) instanceof Monster monster) {
            body.monster = monster;
            body.sprite = monster.sprite();
            body.radius = monster.radius();
            body.height = monster.height();
            body.health = monster.health();
            body.solid = true;
            body.deaf = (thing.flags() & 8) != 0;
            body.floats = monster.sprite().equals("HEAD") || monster.sprite().equals("SKUL");
            if (body.floats) {
                body.z = body.wasZ = body.sector.floor + 8;
            }
            monsters++;
        } else if (Kinds.ITEMS.get(thing.type()) instanceof Kinds.Item item) {
            body.item = item;
            body.sprite = item.sprite();
            body.frames = item.frames();
            body.radius = 20;
            body.height = 16;
            allItems++;
        } else if (Kinds.DECOR.get(thing.type()) instanceof Kinds.Decor decor) {
            body.decor = decor;
            body.sprite = decor.sprite();
            body.frames = decor.frames();
            body.radius = decor.radius();
            body.height = 16;
            body.solid = decor.radius() > 0;
            body.hangs = decor.hangs();
            body.light = decor.light();
        } else if (thing.type() == 2035) {
            body.sprite = "BAR1";
            body.frames = "AB";
            body.radius = 10;
            body.height = 42;
            body.health = 20;
            body.solid = true;
            body.barrel = true;
        } else {
            return;
        }
        bodies.add(body);
    }

    // hearing and saying

    void noise(String name, float x, float y) {
        float dx = x - player.x;
        float dy = y - player.y;
        float distance = (float) Math.hypot(dx, dy);
        float loud = Math.clamp(1 - (distance - 160) / 1100, 0, 1);
        if (loud > 0 && sounds.size() < 24) {
            float side = distance < 1 ? 0 : (float) (Math.sin(player.angle) * dx - Math.cos(player.angle) * dy) / distance;
            sounds.add(new Sound(name, loud, side * 0.8f));
        }
    }

    List<Sound> hear() {
        var heard = List.copyOf(sounds);
        sounds.clear();
        return heard;
    }

    void say(String what) {
        message = what;
        messageTics = 4 * TICS;
    }

    // moving about

    /** What {@link #room} has found. */
    private float floor;
    private float ceiling;
    private float drop;
    private Line wall;
    private Body bump;

    /** @return whether there is room for a body at a place, and leaves the floor and the ceiling there, or what is in the way */
    private boolean room(Body body, float x, float y) {
        var sector = level.at(x, y);
        wall = null;
        bump = null;
        if (sector == null) {
            return false;
        }
        floor = drop = sector.floor;
        ceiling = sector.ceiling;
        float r = body.radius;
        for (int row = level.row(y - r); row <= level.row(y + r); row++) {
            for (int column = level.column(x - r); column <= level.column(x + r); column++) {
                for (var line : level.cells.get(row * level.columns + column)) {
                    if (Math.max(line.x, line.x + line.dx) <= x - r || Math.min(line.x, line.x + line.dx) >= x + r || Math.max(line.y, line.y + line.dy) <= y - r
                            || Math.min(line.y, line.y + line.dy) >= y + r || Math.abs(line.dx * (y - line.y) - line.dy * (x - line.x)) >= r * (Math.abs(line.dx) + Math.abs(line.dy))) {
                        continue;
                    }
                    if (line.back == null || (line.flags & 1) != 0 && body.damage == 0 || (line.flags & 2) != 0 && body.monster != null) {
                        wall = line;
                        return false;
                    }
                    float low = Math.max(line.front.sector.floor, line.back.sector.floor);
                    float high = Math.min(line.front.sector.ceiling, line.back.sector.ceiling);
                    if (high - low < body.height || low - body.z > STEP || high - body.z < body.height) {
                        wall = line;
                    }
                    floor = Math.max(floor, low);
                    ceiling = Math.min(ceiling, high);
                    drop = Math.min(drop, Math.min(line.front.sector.floor, line.back.sector.floor));
                }
            }
        }
        for (var other : bodies) {
            if (other.solid && meets(body, other, x, y)) {
                bump = other;
                return false;
            }
        }
        if (body != player && player.health > 0 && meets(body, player, x, y)) {
            bump = player;
            return false;
        }
        return ceiling - floor >= body.height && floor - body.z <= STEP && ceiling - body.z >= body.height && (body.monster == null || body.floats || floor - drop <= STEP);
    }

    private static boolean meets(Body body, Body other, float x, float y) {
        float reach = body.radius + other.radius;
        return other != body && other != body.owner && Math.abs(other.x - x) < reach && Math.abs(other.y - y) < reach && (body.damage == 0 || body.z < other.z + other.height && body.z + body.height > other.z);
    }

    private boolean move(Body body, float dx, float dy) {
        float x = body.x + dx;
        float y = body.y + dy;
        if (!room(body, x, y)) {
            return false;
        }
        float oldX = body.x;
        float oldY = body.y;
        body.x = x;
        body.y = y;
        body.sector = level.at(x, y);
        cross(body, oldX, oldY);
        return true;
    }

    /** Lines that do something to whoever walks over them. */
    private void cross(Body body, float oldX, float oldY) {
        if (body.damage > 0) {
            return;
        }
        var touched = new ArrayList<Line>();
        for (int row = level.row(Math.min(oldY, body.y)); row <= level.row(Math.max(oldY, body.y)); row++) {
            for (int column = level.column(Math.min(oldX, body.x)); column <= level.column(Math.max(oldX, body.x)); column++) {
                for (var line : level.cells.get(row * level.columns + column)) {
                    if (line.special != 0 && !touched.contains(line) && side(line, oldX, oldY) != side(line, body.x, body.y) && between(line, oldX, oldY, body.x, body.y)) {
                        touched.add(line);
                    }
                }
            }
        }
        for (var line : touched) {
            String own = machines.touch(line, Machines.How.WALK, keys, body != player);
            if ("teleport".equals(own) && side(line, oldX, oldY)) {
                teleport(body, line.tag);
                return;
            } else if (own != null && own.endsWith("exit") && body == player) {
                ending = own;
            }
        }
    }

    /** @return whether a point is in front of a line */
    private static boolean side(Line line, float x, float y) {
        return line.dx * (y - line.y) - line.dy * (x - line.x) <= 0;
    }

    private static boolean between(Line line, float ax, float ay, float bx, float by) {
        float a = (bx - ax) * (line.y - ay) - (by - ay) * (line.x - ax);
        float b = (bx - ax) * (line.y + line.dy - ay) - (by - ay) * (line.x + line.dx - ax);
        return a * b <= 0;
    }

    private void teleport(Body body, int tag) {
        for (var to : bodies) {
            if (to.sprite == null && to.doing == Doing.LIES && to.sector.tag == tag) {
                puff("TFOG", "ABCDEFGHIJ", body.x, body.y, body.z, new float[] {0.2f, 1.5f, 0.3f});
                body.place(to.x, to.y);
                body.angle = to.angle;
                body.vx = body.vy = 0;
                puff("TFOG", "ABCDEFGHIJ", to.x + 20 * (float) Math.cos(to.angle), to.y + 20 * (float) Math.sin(to.angle), body.z, new float[] {0.2f, 1.5f, 0.3f});
                noise("DSTELEPT", to.x, to.y);
                return;
            }
        }
    }

    /** Whether something is squeezed in a sector that moves. */
    private boolean stuck(Sector sector) {
        if (squeezed(player, sector)) {
            return true;
        }
        for (var body : bodies) {
            if (body.solid && body.health > 0 && squeezed(body, sector)) {
                return true;
            }
        }
        return false;
    }

    private boolean squeezed(Body body, Sector sector) {
        boolean near = body.sector == sector;
        for (var line : near ? List.<Line>of() : sector.lines) {
            near |= Math.max(line.x, line.x + line.dx) > body.x - body.radius && Math.min(line.x, line.x + line.dx) < body.x + body.radius && Math.max(line.y, line.y + line.dy) > body.y - body.radius
                    && Math.min(line.y, line.y + line.dy) < body.y + body.radius && Math.abs(line.dx * (body.y - line.y) - line.dy * (body.x - line.x)) < body.radius * (Math.abs(line.dx) + Math.abs(line.dy));
        }
        return near && sector.ceiling - Math.max(sector.floor, body.sector == null ? sector.floor : body.sector.floor) < body.height;
    }

    /** Up and down. */
    private void fall(Body body) {
        room(body, body.x, body.y);
        float ground = Math.max(floor, body.sector.floor);
        if (body.floats && body.health > 0) {
            float aim = Math.clamp(player.z + 10, ground, Math.max(ground, ceiling - body.height));
            body.z += Math.clamp(aim - body.z, -4, 4);
        } else if (body.z > ground) {
            body.vz -= 1;
            body.z = Math.max(body.z + body.vz, ground);
            if (body.z == ground && body == player && body.vz < -8) {
                noise("DSOOF", body.x, body.y);
            }
        } else {
            body.z = ground;
        }
        if (body.z <= ground) {
            body.vz = 0;
        }
    }

    // seeing and shooting

    /** What a line of sight or a bullet has met. */
    private record Met(Body body, Line line, float x, float y, float z, float distance) {
    }

    /**
     * Along a line, as {@link Trace} does it on the GPU.
     *
     * @param who
     *     does not meet itself
     * @param onlyWalls
     *     goes through bodies
     */
    private Met look(Body who, float x, float y, float z, float dx, float dy, float slope, float far, boolean onlyWalls) {
        float best = far;
        Line line = null;
        Body body = null;
        int column = (int) ((x - level.left) / Level.CELL);
        int row = (int) ((y - level.bottom) / Level.CELL);
        float perX = Math.abs(Level.CELL / dx);
        float perY = Math.abs(Level.CELL / dy);
        float nextX = dx == 0 ? Float.MAX_VALUE : (level.left + (column + (dx > 0 ? 1 : 0)) * Level.CELL - x) / dx;
        float nextY = dy == 0 ? Float.MAX_VALUE : (level.bottom + (row + (dy > 0 ? 1 : 0)) * Level.CELL - y) / dy;
        for (float leave = 0; leave < best && column >= 0 && row >= 0 && column < level.columns && row < level.rows;) {
            for (var l : level.cells.get(row * level.columns + column)) {
                float turn = dx * l.dy - dy * l.dx;
                float t = ((l.x - x) * l.dy - (l.y - y) * l.dx) / turn;
                float s = ((l.x - x) * dy - (l.y - y) * dx) / turn;
                if (turn != 0 && t > 0.01f && t < best && s >= 0 && s <= 1) {
                    float at = z + slope * t;
                    if (l.back == null || at <= Math.max(l.front.sector.floor, l.back.sector.floor) || at >= Math.min(l.front.sector.ceiling, l.back.sector.ceiling)) {
                        best = t;
                        line = l;
                    }
                }
            }
            leave = Math.min(nextX, nextY);
            if (nextX < nextY) {
                column += dx > 0 ? 1 : -1;
                nextX += perX;
            } else {
                row += dy > 0 ? 1 : -1;
                nextY += perY;
            }
        }
        if (!onlyWalls) {
            for (int i = -1; i < bodies.size(); i++) {
                var b = i < 0 ? player : bodies.get(i);
                if (b != who && b.shootable()) {
                    float t = (b.x - x) * dx + (b.y - y) * dy;
                    float off = Math.abs((b.x - x) * dy - (b.y - y) * dx);
                    float at = z + slope * t;
                    if (t > 0 && t < best && off < b.radius && at > b.z && at < b.z + b.height) {
                        best = t;
                        body = b;
                        line = null;
                    }
                }
            }
        }
        return new Met(body, line, x + dx * best, y + dy * best, z + slope * best, best);
    }

    /** How far a bullet of the player would fly if there were nobody. */
    float wallAhead(float angle, float slope) {
        return look(player, player.x, player.y, player.z + EYES, (float) Math.cos(angle), (float) Math.sin(angle), slope, 1e5f, true).distance;
    }

    boolean sees(Body a, Body b) {
        float dx = b.x - a.x;
        float dy = b.y - a.y;
        float distance = (float) Math.hypot(dx, dy);
        if (distance < 1) {
            return true;
        }
        float from = a.z + a.height * 0.75f;
        for (float part : new float[] {0.8f, 0.3f}) {
            if (look(a, a.x, a.y, from, dx / distance, dy / distance, (b.z + b.height * part - from) / distance, distance, true).line == null) {
                return true;
            }
        }
        return false;
    }

    private void bullet(Body who, float angle, float slope, int damage, float reach) {
        float from = who.z + (who == player ? eyes - 6 : who.height * 0.6f);
        float dx = (float) Math.cos(angle);
        float dy = (float) Math.sin(angle);
        var met = look(who, who.x, who.y, from, dx, dy, slope, reach, false);
        if (met.body != null) {
            puff("BLUD", "CBA", met.x - 6 * dx, met.y - 6 * dy, met.z, null);
            hurt(met.body, who, damage);
        } else if (met.line != null) {
            puff("PUFF", "ABCD", met.x - 5 * dx, met.y - 5 * dy, met.z, new float[] {0.25f, 0.18f, 0.08f});
            if (who == player && met.line.special != 0) {
                machines.touch(met.line, Machines.How.SHOOT, keys, false);
            }
        }
    }

    private Body puff(String sprite, String frames, float x, float y, float z, float[] light) {
        var body = new Body(x, y);
        body.z = body.wasZ = z;
        body.sprite = sprite;
        body.frames = frames;
        body.doing = Doing.BURSTS;
        body.light = light;
        if (body.sector != null) {
            bodies.add(body);
        }
        return body;
    }

    private void ball(Body who, String sprite, float angle, float slope, float speed, int damage, float[] light) {
        var ball = new Body(who.x + 8 * (float) Math.cos(angle), who.y + 8 * (float) Math.sin(angle));
        if (ball.sector == null) {
            return;
        }
        ball.z = ball.wasZ = who.z + 32;
        ball.angle = angle;
        ball.vx = speed * (float) Math.cos(angle);
        ball.vy = speed * (float) Math.sin(angle);
        ball.vz = speed * slope;
        ball.radius = 8;
        ball.height = 8;
        ball.sprite = sprite;
        ball.frames = sprite.equals("MISL") ? "A" : "AB";
        ball.doing = Doing.FLIES;
        ball.damage = damage;
        ball.owner = who;
        ball.light = light;
        bodies.add(ball);
    }

    void hurt(Body body, Body by, int damage) {
        if (body.health <= 0) {
            return;
        }
        if (body == player) {
            damage = skill == 0 ? (damage + 1) / 2 : damage;
            int kept = Math.min(armour, damage / (armour > 100 ? 2 : 3));
            armour -= kept;
            body.health -= damage - kept;
            hurt = Math.min(hurt + damage, 24);
            noise(body.health > 0 ? "DSPLPAIN" : "DSPLDETH", body.x, body.y);
            if (body.health <= 0) {
                body.health = 0;
                body.solid = false;
                say("You are dead. Press Space to try again");
            }
            return;
        }
        body.health -= damage;
        if (by != null) {
            float angle = (float) Math.atan2(body.y - by.y, body.x - by.x);
            float push = body.barrel ? 0 : Math.min(damage / 12f, 8);
            body.vx += push * (float) Math.cos(angle);
            body.vy += push * (float) Math.sin(angle);
        }
        if (body.health <= 0) {
            body.since = 0;
            body.solid = false;
            if (body.barrel) {
                body.solid = false;
                body.doing = Doing.BURSTS;
                body.sprite = "BEXP";
                body.frames = "ABCDE";
                body.light = new float[] {3, 1.8f, 0.6f};
                noise("DSBAREXP", body.x, body.y);
                blast(body, by == null ? body : by, 128);
            } else {
                body.doing = Doing.DIES;
                kills++;
                noise(body.monster.dies(), body.x, body.y);
                String drops = body.monster.sprite().equals("POSS") ? "CLIP" : body.monster.sprite().equals("SPOS") ? "SHOT" : null;
                if (drops != null) {
                    var item = new Body(body.x, body.y);
                    item.item = drops.equals("CLIP") ? new Kinds.Item("CLIP", "A", "bullets", 5) : Kinds.ITEMS.get(2001);
                    item.sprite = drops;
                    item.frames = "A";
                    item.radius = 20;
                    bodies.add(item);
                }
                if (level.name.equals("E1M8") && body.monster.sprite().equals("BOSS") && bodies.stream().noneMatch(b -> b.monster == body.monster && b.health > 0)) {
                    machines.lower(666);
                }
            }
        } else if (body.monster != null) {
            if (random.nextInt(256) < body.monster.painChance()) {
                body.doing = Doing.SUFFERS;
                body.since = 0;
                noise(body.monster.hurts(), body.x, body.y);
            } else if (body.doing == Doing.STANDS) {
                wake(body);
            }
        }
    }

    private void blast(Body at, Body by, int damage) {
        for (var body : List.copyOf(bodies)) {
            blast(at, by, damage, body);
        }
        blast(at, by, damage, player);
    }

    private void blast(Body at, Body by, int damage, Body body) {
        float distance = Math.max(Math.max(Math.abs(body.x - at.x), Math.abs(body.y - at.y)) - body.radius, 0);
        if (body != at && body.shootable() && distance < damage && sees(at, body)) {
            hurt(body, by, (int) (damage - distance));
        }
    }

    private void wake(Body body) {
        body.doing = Doing.HUNTS;
        body.since = 0;
        body.rest = 20 + random.nextInt(30);
        noise(body.monster.wakes(), body.x, body.y);
    }

    /** A shot is heard through all openings, but not through more than one line that muffles. */
    private void alarm(Sector from) {
        alarmed.clear();
        var next = new ArrayList<Sector>(List.of(from));
        while (!next.isEmpty()) {
            var sector = next.removeLast();
            if (alarmed.add(sector)) {
                for (var line : sector.lines) {
                    if (line.back != null && (line.flags & 64) == 0 && Math.min(line.front.sector.ceiling, line.back.sector.ceiling) > Math.max(line.front.sector.floor, line.back.sector.floor)) {
                        next.add(line.front.sector == sector ? line.back.sector : line.front.sector);
                    }
                }
            }
        }
        for (var body : bodies) {
            if (body.monster != null && body.doing == Doing.STANDS && !body.deaf && alarmed.contains(body.sector)) {
                wake(body);
            }
        }
    }

    // one tic

    void tic(Input input) {
        tics++;
        player.wasX = player.x;
        player.wasY = player.y;
        player.wasZ = player.z;
        machines.tic();
        if (player.health > 0) {
            play(input);
        } else {
            eyes = Math.max(eyes - 1, 8);
            fall(player);
        }
        for (var body : List.copyOf(bodies)) {
            body.wasX = body.x;
            body.wasY = body.y;
            body.wasZ = body.z;
            body.since++;
            switch (body.doing) {
                case FLIES -> fly(body);
                case BURSTS, LIES -> {
                }
                default -> {
                    if (body.monster != null) {
                        live(body);
                    }
                }
            }
            if (body.hangs) {
                body.z = body.sector.ceiling;
            } else if (body.doing != Doing.FLIES && body.doing != Doing.BURSTS && body.sector != null) {
                if (body.monster != null) {
                    fall(body);
                } else {
                    body.z = body.sector.floor;
                }
            }
        }
        bodies.removeIf(b -> b.doing == Doing.BURSTS && b.since >= b.frames.length() * 4);
        hurt = Math.max(hurt - 1, 0);
        glad = Math.max(glad - 1, 0);
        suit = Math.max(suit - 1, 0);
        if (messageTics > 0 && --messageTics == 0) {
            message = "";
        }
    }

    private void play(Input input) {
        player.angle -= input.turn;
        pitch = Math.clamp(pitch - input.pitch, -0.9f, 0.9f);
        float push = (input.run ? 1.56f : 0.95f);
        float ahead = (input.forward ? push : 0) - (input.back ? push : 0);
        float aside = 0.8f * ((input.right ? push : 0) - (input.left ? push : 0));
        float cos = (float) Math.cos(player.angle);
        float sin = (float) Math.sin(player.angle);
        if (player.z <= player.sector.floor + 1 || player.vz == 0) {
            player.vx += ahead * cos + aside * sin;
            player.vy += ahead * sin - aside * cos;
        }
        slide(player.vx, player.vy);
        player.vx *= 0.90625f;
        player.vy *= 0.90625f;
        float before = player.z;
        fall(player);
        if (player.z > before) { // a step up: the eyes follow slowly
            eyes -= player.z - before;
        }
        eyes += Math.clamp((EYES - eyes) * 0.3f, -4, 4);
        float speed = (float) Math.hypot(player.vx, player.vy);
        bob = Math.min(speed * speed / 16, 6) * (float) Math.sin(tics * 0.32f);

        for (var body : List.copyOf(bodies)) {
            if (body.item != null && Math.abs(body.x - player.x) < 36 && Math.abs(body.y - player.y) < 36 && Math.abs(body.z - player.z) < 56 && take(body.item)) {
                bodies.remove(body);
                items++;
                glad = 6;
            }
        }
        if (player.z <= player.sector.floor) {
            int special = player.sector.special;
            int damage = special == 7 ? 5 : special == 5 ? 10 : special == 16 || special == 4 || special == 11 ? 20 : 0;
            if (damage > 0 && suit == 0 && tics % 32 == 0) {
                hurt(player, null, damage);
            }
            if (special == 9) {
                player.sector.special = 0;
                secrets++;
                say("You found a secret");
                noise("DSITMBK", player.x, player.y);
            }
        }
        if (input.use && !used) {
            use();
        }
        used = input.use;
        if (input.weapon >= 0 && input.weapon < has.length && has[input.weapon] && firing < 0 && weapon != input.weapon) {
            weapon = input.weapon;
            say(WEAPONS[weapon].name);
        }
        shoot(input.fire);
    }

    private void slide(float dx, float dy) {
        if (Math.abs(dx) + Math.abs(dy) < 0.01f) {
            return;
        }
        int parts = (int) (Math.max(Math.abs(dx), Math.abs(dy)) / 12) + 1;
        for (int i = 0; i < parts; i++) {
            float mx = dx / parts;
            float my = dy / parts;
            if (move(player, mx, my)) {
                continue;
            }
            var along = wall; // moving looks for another
            if (along != null) {
                float part = (mx * along.dx + my * along.dy) / (along.dx * along.dx + along.dy * along.dy);
                if (move(player, part * along.dx, part * along.dy)) {
                    player.vx = part * along.dx * parts;
                    player.vy = part * along.dy * parts;
                    return;
                }
            }
            if (!move(player, mx, 0)) {
                player.vx = 0;
                if (!move(player, 0, my)) {
                    player.vy = 0;
                    return;
                }
            } else {
                player.vy = 0;
            }
        }
    }

    private void use() {
        float cos = (float) Math.cos(player.angle);
        float sin = (float) Math.sin(player.angle);
        float reach = 64;
        // the nearest line ahead that does something, unless a wall is in the way
        Line nearest = null;
        float best = reach;
        for (var line : level.lines) {
            float turn = cos * line.dy - sin * line.dx;
            float t = ((line.x - player.x) * line.dy - (line.y - player.y) * line.dx) / turn;
            float s = ((line.x - player.x) * sin - (line.y - player.y) * cos) / turn;
            if (turn != 0 && t > 0 && t < best && s >= 0 && s <= 1) {
                boolean open = line.back != null && Math.min(line.front.sector.ceiling, line.back.sector.ceiling) > Math.max(line.front.sector.floor, line.back.sector.floor);
                var rule = Machines.rule(line);
                if (rule != null && rule.how() == Machines.How.USE && side(line, player.x, player.y) || !open) {
                    best = t;
                    nearest = line;
                }
            }
        }
        if (nearest != null && Machines.rule(nearest) != null && side(nearest, player.x, player.y)) {
            String own = machines.touch(nearest, Machines.How.USE, keys, false);
            if (own != null && own.endsWith("exit")) {
                ending = own;
            }
        } else if (nearest != null) {
            noise("DSNOWAY", player.x, player.y);
        }
    }

    private boolean take(Kinds.Item item) {
        String sound = "DSITEMUP";
        switch (item.gives()) {
            case "health" -> {
                if (player.health >= 100) {
                    return false;
                }
                player.health = Math.min(player.health + item.amount(), 100);
            }
            case "bonus" -> player.health = Math.min(player.health + item.amount(), 200);
            case "armour+" -> armour = Math.min(armour + item.amount(), 200);
            case "armour" -> {
                if (armour >= item.amount()) {
                    return false;
                }
                armour = item.amount();
            }
            case "weapon" -> {
                boolean fresh = !has[item.amount()];
                String kind = WEAPONS[item.amount()].ammo;
                if (!fresh && (kind == null || full(kind))) {
                    return false;
                }
                has[item.amount()] = true;
                if (kind != null) {
                    ammo.merge(kind, kind.equals("bullets") ? 20 : kind.equals("shells") ? 8 : kind.equals("rockets") ? 2 : 40, Integer::sum);
                }
                if (fresh && item.amount() > weapon) {
                    weapon = item.amount();
                    firing = -1;
                }
                say("You have the " + WEAPONS[item.amount()].name.toLowerCase(java.util.Locale.ROOT));
                sound = "DSWPNUP";
            }
            case "key" -> {
                if (keys[item.amount()]) {
                    return false;
                }
                keys[item.amount()] = true;
                say("You have the " + new String[] {"blue", "yellow", "red"}[item.amount()] + " key");
            }
            case "pack" -> {
                ammo.merge("bullets", 10, Integer::sum);
                ammo.merge("shells", 4, Integer::sum);
                ammo.merge("rockets", 1, Integer::sum);
                ammo.merge("cells", 20, Integer::sum);
            }
            case "suit" -> suit = item.amount() * TICS;
            default -> {
                if (full(item.gives())) {
                    return false;
                }
                ammo.merge(item.gives(), item.amount(), Integer::sum);
            }
        }
        noise(sound, player.x, player.y);
        return true;
    }

    private boolean full(String kind) {
        int most = switch (kind) {
            case "bullets" -> 400;
            case "shells", "rockets" -> 100;
            default -> 600;
        };
        return ammo.get(kind) >= most;
    }

    private void shoot(boolean trigger) {
        var gun = WEAPONS[weapon];
        if (firing >= 0 && ++firing >= (gun.fires.length() - 4) * gun.tics) {
            firing = -1;
        }
        if (firing >= 0 || !trigger) {
            return;
        }
        if (gun.ammo != null && ammo.get(gun.ammo) <= 0) {
            for (int i = has.length - 1; i >= 0; i--) { // the best one that is loaded
                if (has[i] && i != 4 && (WEAPONS[i].ammo == null || ammo.get(WEAPONS[i].ammo) > 0)) {
                    weapon = i;
                    return;
                }
            }
            say("No ammunition");
            return;
        }
        firing = 0;
        if (gun.ammo != null) {
            ammo.merge(gun.ammo, -1, Integer::sum);
        }
        noise(gun.sound, player.x, player.y);
        alarm(player.sector);
        float slope = aim();
        switch (weapon) {
            case 0 -> bullet(player, player.angle + spread(0.1f), slope, 2 * (1 + random.nextInt(10)), 66);
            case 4 -> ball(player, "MISL", player.angle, slope, 20, 20 * (1 + random.nextInt(8)), new float[] {1.6f, 0.9f, 0.35f});
            case 5 -> ball(player, "PLSS", player.angle, slope, 25, 5 * (1 + random.nextInt(8)), new float[] {0.3f, 0.5f, 1.8f});
            default -> {
                for (int i = 0; i < gun.bullets; i++) {
                    bullet(player, player.angle + spread(gun.spread), slope, 5 * (1 + random.nextInt(3)), 2048);
                }
            }
        }
    }

    private float spread(float most) {
        return (random.nextFloat() - random.nextFloat()) * most;
    }

    /** Up or down to whatever stands ahead, near to where the player looks. */
    private float aim() {
        float best = 0.12f;
        float slope = pitch;
        for (var body : bodies) {
            if (body.shootable()) {
                float dx = body.x - player.x;
                float dy = body.y - player.y;
                float ahead = dx * (float) Math.cos(player.angle) + dy * (float) Math.sin(player.angle);
                float off = Math.abs(dx * (float) Math.sin(player.angle) - dy * (float) Math.cos(player.angle));
                float to = (body.z + body.height / 2 - player.z - eyes + 6) / Math.max(ahead, 1);
                if (ahead > 0 && off < body.radius + ahead * 0.03f && Math.abs(to - pitch) < 0.5f && off / ahead < best && sees(player, body)) {
                    best = off / ahead;
                    slope = to;
                }
            }
        }
        return slope;
    }

    private void fly(Body ball) {
        ball.z += ball.vz;
        boolean free = room(ball, ball.x + ball.vx, ball.y + ball.vy);
        if (free) {
            ball.x += ball.vx;
            ball.y += ball.vy;
            ball.sector = level.at(ball.x, ball.y);
            free = ball.z > ball.sector.floor && ball.z + ball.height < ball.sector.ceiling;
        } else if (wall == null && bump == null) {
            free = floor - ball.z <= 0 && ceiling - ball.z >= ball.height; // steps are for feet
        }
        if (free) {
            return;
        }
        if (bump != null && bump.shootable()) {
            hurt(bump, ball.owner, ball.damage);
        }
        ball.doing = Doing.BURSTS;
        ball.since = 0;
        if (ball.sprite.equals("MISL")) {
            ball.frames = "BCD";
            ball.light = new float[] {3, 1.8f, 0.7f};
            noise("DSBAREXP", ball.x, ball.y);
            blast(ball, ball.owner, 128);
        } else {
            boolean plasma = ball.sprite.equals("PLSS");
            ball.sprite = plasma ? "PLSE" : ball.sprite;
            ball.frames = plasma ? "ABCDE" : "CDE";
            noise("DSFIRXPL", ball.x, ball.y);
        }
        ball.damage = 0;
    }

    // monsters

    private void live(Body body) {
        var kind = body.monster;
        if (Math.abs(body.vx) + Math.abs(body.vy) > 0.05f) { // pushed by a shot, or charging
            boolean free = move(body, body.vx, body.vy);
            boolean charging = body.doing == Doing.ATTACKS && kind.how() == Attack.CHARGE;
            if (!free && charging) {
                if (bump == player) {
                    hurt(player, body, 3 * (1 + random.nextInt(8)));
                }
                body.doing = Doing.HUNTS;
            }
            float slow = !free ? 0 : charging ? 1 : 0.8f;
            body.vx *= slow;
            body.vy *= slow;
        }
        switch (body.doing) {
            case STANDS -> {
                if (body.since % 8 == 0 && player.health > 0) {
                    float dx = player.x - body.x;
                    float dy = player.y - body.y;
                    boolean ahead = dx * Math.cos(body.angle) + dy * Math.sin(body.angle) > 0 || Math.hypot(dx, dy) < 64;
                    if (ahead && Math.hypot(dx, dy) < 2000 && sees(body, player)) {
                        wake(body);
                    }
                }
            }
            case HUNTS -> hunt(body);
            case ATTACKS -> {
                if (kind.how() == Attack.CHARGE) {
                    if (body.since > 40) {
                        body.vx = body.vy = 0;
                        body.doing = Doing.HUNTS;
                    }
                } else if (body.since == 12) {
                    attack(body);
                } else if (body.since >= 8 * kind.attack().length()) {
                    body.doing = Doing.HUNTS;
                    body.since = 0;
                }
            }
            case SUFFERS -> {
                if (body.since > 8) {
                    body.doing = Doing.HUNTS;
                    body.since = 0;
                }
            }
            case DIES -> {
                if (body.since == 5 * kind.death().length()) {
                    body.doing = Doing.LIES;
                    body.height = 8;
                }
            }
            default -> {
            }
        }
    }

    private void hunt(Body body) {
        var kind = body.monster;
        body.rest--;
        if (player.health <= 0) {
            return;
        }
        float dx = player.x - body.x;
        float dy = player.y - body.y;
        float distance = (float) Math.hypot(dx, dy);
        boolean near = distance < player.radius + body.radius + 24 && Math.abs(player.z - body.z) < 64;
        if (body.rest <= 0 && (near || kind.how() != Attack.BITE && distance < 1400 && random.nextInt(24) == 0) && sees(body, player)) {
            body.angle = (float) Math.atan2(dy, dx);
            body.doing = Doing.ATTACKS;
            body.since = 0;
            body.rest = near ? 10 : 30 + random.nextInt(50);
            if (kind.how() == Attack.CHARGE) {
                noise(kind.fires(), body.x, body.y);
                body.vx = 20 * dx / distance;
                body.vy = 20 * dy / distance;
            }
            return;
        }
        if (tics % 4 != 0) {
            return;
        }
        if (random.nextInt(400) == 0) {
            noise(kind.sprite().equals("TROO") ? "DSBGACT" : kind.sprite().equals("SARG") ? "DSDMACT" : "DSPOSACT", body.x, body.y);
        }
        if (--body.keep < 0 || !step(body)) {
            turn(body, dx, dy);
        }
    }

    private boolean step(Body body) {
        if (body.heading < 0) {
            return false;
        }
        float angle = body.heading * (float) Math.PI / 4;
        float speed = body.monster.speed();
        if (move(body, speed * (float) Math.cos(angle), speed * (float) Math.sin(angle))) {
            float turn = (float) Math.IEEEremainder(angle - body.angle, 2 * Math.PI);
            body.angle += Math.clamp(turn, -0.8f, 0.8f);
            return true;
        }
        if (wall != null && wall.special == 1) { // they can open doors
            machines.touch(wall, Machines.How.USE, keys, true);
        }
        return false;
    }

    /** Towards the player if it can, else around. */
    private void turn(Body body, float dx, float dy) {
        int straight = Math.floorMod(Math.round((float) Math.atan2(dy, dx) * 4 / (float) Math.PI), 8);
        int back = body.heading < 0 ? -1 : (body.heading + 4) % 8;
        int hand = random.nextBoolean() ? 1 : 7;
        for (int turn : new int[] {0, hand, 8 - hand, 2 * hand, 16 - 2 * hand, 3 * hand, 24 - 3 * hand, 4}) {
            int heading = (straight + turn) % 8;
            if (heading != back || turn == 4) {
                body.heading = heading;
                if (step(body)) {
                    body.keep = turn == 0 ? 2 + random.nextInt(6) : 4 + random.nextInt(12);
                    return;
                }
            }
        }
        body.heading = -1;
    }

    private void attack(Body body) {
        var kind = body.monster;
        float dx = player.x - body.x;
        float dy = player.y - body.y;
        float distance = (float) Math.hypot(dx, dy);
        float angle = (float) Math.atan2(dy, dx);
        float slope = (player.z + 32 - body.z - body.height * 0.6f) / Math.max(distance, 1);
        boolean near = distance < player.radius + body.radius + 28;
        switch (kind.how()) {
            case BULLET -> {
                noise(kind.fires(), body.x, body.y);
                bullet(body, angle + spread(0.35f), slope, 3 * (1 + random.nextInt(5)), 2048);
            }
            case SHELLS -> {
                noise(kind.fires(), body.x, body.y);
                for (int i = 0; i < 3; i++) {
                    bullet(body, angle + spread(0.35f), slope, 3 * (1 + random.nextInt(5)), 2048);
                }
            }
            case BITE -> {
                noise(kind.fires(), body.x, body.y);
                if (near) {
                    hurt(player, body, 4 * (1 + random.nextInt(10)));
                }
            }
            case BALL -> {
                if (near) {
                    noise("DSCLAW", body.x, body.y);
                    hurt(player, body, 3 * (1 + random.nextInt(8)));
                } else {
                    noise(kind.fires(), body.x, body.y);
                    boolean baron = kind.shot().equals("BAL7");
                    float[] light = baron ? new float[] {0.3f, 1.6f, 0.3f} : kind.shot().equals("BAL2") ? new float[] {1.3f, 0.3f, 1.2f} : new float[] {1.7f, 0.6f, 0.15f};
                    ball(body, kind.shot(), angle, (player.z + 28 - body.z - 32) / Math.max(distance, 1), baron ? 15 : 10, (baron ? 8 : 3) * (1 + random.nextInt(8)), light);
                }
            }
            default -> {
            }
        }
    }

    // what is seen

    /** The frame of a body, as a letter. */
    char frame(Body body) {
        if (body.monster != null) {
            var kind = body.monster;
            return switch (body.doing) {
                case HUNTS -> kind.walk().charAt(tics / 5 % kind.walk().length());
                case ATTACKS -> kind.attack().charAt(Math.min(body.since / 8, kind.attack().length() - 1));
                case SUFFERS -> kind.pain().charAt(0);
                case DIES -> kind.death().charAt(Math.min(body.since / 5, kind.death().length() - 1));
                case LIES -> kind.death().charAt(kind.death().length() - 1);
                default -> kind.walk().charAt(0);
            };
        }
        if (body.doing == Doing.BURSTS) {
            return body.frames.charAt(Math.min(body.since / 4, body.frames.length() - 1));
        }
        return body.frames.charAt(tics / 6 % body.frames.length());
    }

    /** Whether the last shot still lights up the room. */
    boolean flash() {
        return firing >= 0 && firing < 4 && weapon != 0;
    }

    /** The picture of the gun, and of the fire before it or "". */
    String[] gun() {
        var gun = WEAPONS[weapon];
        if (firing < 0) {
            return new String[] {gun.ready + "0", ""};
        }
        int frame = Math.min(firing / gun.tics, gun.fires.length() - 5);
        String fire = gun.flash.length() > 4 + firing / 3 ? gun.flash.substring(0, 4) + gun.flash.charAt(4 + firing / 3) + "0" : "";
        return new String[] {gun.fires.substring(0, 4) + gun.fires.charAt(4 + frame) + "0", fire};
    }

    String weaponName() {
        return WEAPONS[weapon].name;
    }

    String ammoKind() {
        return WEAPONS[weapon].ammo;
    }

    @Override
    public String toString() {
        return level.name + " tic " + tics + " health " + player.health + " kills " + kills + "/" + monsters + " " + Arrays.toString(keys);
    }
}
