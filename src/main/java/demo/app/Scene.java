package demo.app;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Puts a {@link Game} before the {@link Eye}: which picture each thing shows, and which lights are on. */
final class Scene {

    /** A picture, and whether to mirror it. */
    private record Turn(String lump, boolean mirrored) {
    }

    private static final float LAMP = 7000;

    final World world;
    private final Map<String, Turn[]> turns = new HashMap<>(); // by sprite and frame, for the eight directions
    private float flashed;

    Scene(Wad wad, Level level, Game game) {
        for (String lump : wad.names("")) {
            if (lump.length() == 6 || lump.length() == 8) {
                for (int at = 4; at < lump.length(); at += 2) {
                    int direction = lump.charAt(at + 1) - '0';
                    if (direction >= 0 && direction <= 8) {
                        var all = turns.computeIfAbsent(lump.substring(0, 4) + lump.charAt(at), _ -> new Turn[8]);
                        for (int i = 0; i < 8; i++) {
                            if (direction == 0 || i == direction - 1) {
                                all[i] = new Turn(lump, at == 6);
                            }
                        }
                    }
                }
            }
        }
        var needed = new java.util.TreeSet<String>(List.of("BLUD", "PUFF", "TFOG", "BEXP", "MISL", "PLSS", "PLSE", "CLIP", "SHOT"));
        for (var body : game.bodies) {
            if (body.sprite != null) {
                needed.add(body.sprite);
            }
            if (body.monster != null && body.monster.shot() != null) {
                needed.add(body.monster.shot());
            }
        }
        var lumps = new ArrayList<String>();
        turns.forEach((key, all) -> {
            if (needed.contains(key.substring(0, 4))) {
                for (var turn : all) {
                    if (turn != null && !lumps.contains(turn.lump)) {
                        lumps.add(turn.lump);
                    }
                }
            }
        });
        world = new World(wad, level, lumps);
    }

    /** @param part of a tic that has passed since the last one */
    void show(Game game, float part, Eye eye, int frame, int look) {
        var player = game.player;
        float x = between(player.wasX, player.x, part);
        float y = between(player.wasY, player.y, part);
        float z = between(player.wasZ, player.z, part) + game.eyes + game.bob;
        z = Math.clamp(z, player.sector.floor + 4, Math.max(player.sector.floor + 5, player.sector.ceiling - 2));

        var seen = new ArrayList<World.Seen>();
        var lights = new ArrayList<float[]>();
        for (var body : game.bodies) {
            if (body.sprite == null || body.sector == null) {
                continue;
            }
            char letter = game.frame(body);
            var all = turns.get(body.sprite + letter);
            if (all == null) {
                continue;
            }
            float bx = between(body.wasX, body.x, part);
            float by = between(body.wasY, body.y, part);
            float bz = between(body.wasZ, body.z, part);
            double towards = Math.atan2(by - y, bx - x) - body.angle + Math.PI * 9 / 8;
            var turn = all[Math.floorMod((int) Math.floor(towards / (Math.PI / 4)), 8)];
            if (turn == null) {
                continue;
            }
            int number = world.sprite(turn.lump);
            var picture = world.picture(number);
            if (body.hangs) {
                bz = body.sector.ceiling - picture.top();
            }
            boolean shot = body.monster != null && body.doing == Game.Doing.ATTACKS && body.since >= 12 && body.since < 17
                    && (body.monster.how() == Kinds.Attack.BULLET || body.monster.how() == Kinds.Attack.SHELLS);
            boolean bright = body.light != null || shot || body.doing == Game.Doing.FLIES || body.monster != null && body.monster.sprite().equals("SKUL");
            seen.add(new World.Seen(bx, by, bz, number, turn.mirrored, bright ? 0.9f : body.item != null ? 0.12f : 0));
            if (shot) {
                lights.add(lamp(bx + 20 * (float) Math.cos(body.angle), by + 20 * (float) Math.sin(body.angle), bz + 34, new float[] {1.6f, 1.1f, 0.5f}, 1, 4));
            } else if (body.light != null) {
                float strength = body.decor != null ? 1 + 0.1f * (float) Math.sin(game.tics * 0.7 + body.x) : body.doing == Game.Doing.BURSTS ? Math.max(1 - body.since / (4f * body.frames.length()), 0) : 1;
                float up = body.decor != null ? Math.max(picture.height() * 0.75f, 12) : body.barrel ? 30 : 4;
                lights.add(lamp(bx, by, bz + up, body.light, strength, body.decor != null ? 10 : 8));
            }
        }
        float cos = (float) Math.cos(player.angle);
        float sin = (float) Math.sin(player.angle);
        float flash = game.flash() ? 1 : 0;
        if (flash > 0) {
            lights.add(lamp(x + 14 * cos, y + 14 * sin, z - 6, game.weapon == 5 ? new float[] {0.4f, 0.6f, 2} : new float[] {2.2f, 1.5f, 0.7f}, 1, 4));
        }
        world.gather(seen);
        world.moveSectors();
        world.moveWalls(game.tics);

        lights.sort(Comparator.comparingDouble(l -> -(l[3] + l[4] + l[5]) / (Math.pow(l[0] - x, 2) + Math.pow(l[1] - y, 2) + 4e4)));
        int count = Math.min(lights.size(), Trace.LIGHTS);
        for (int i = 0; i < count; i++) {
            for (int k = 0; k < Trace.LIGHT; k++) {
                eye.lights.set(Trace.LIGHT * i + k, lights.get(i)[k]);
            }
        }
        float quick = 0; // light that is here for a moment only
        for (var body : game.bodies) {
            if (body.light != null && body.decor == null && Math.hypot(body.x - x, body.y - y) < 700) {
                quick = 1;
            }
        }
        var view = eye.view;
        view.set(Trace.X, x);
        view.set(Trace.Y, y);
        view.set(Trace.Z, z);
        view.set(Trace.COS, cos);
        view.set(Trace.SIN, sin);
        view.set(Trace.PITCH, game.pitch);
        view.set(Trace.LENS, 1.25f);
        view.set(Trace.FRAME, frame);
        view.set(Trace.LIGHT_COUNT, count);
        view.set(Trace.MAP_LEFT, world.level.left);
        view.set(Trace.MAP_BOTTOM, world.level.bottom);
        view.set(Develop.EXPOSURE, 2.4f);
        view.set(Develop.SUDDEN, flash != flashed ? 1 : quick > 0 ? 6 : 24);
        view.set(Develop.HURT, Math.min(game.hurt / 50f, 1));
        view.set(Develop.GLAD, game.glad / 6f);
        view.set(Develop.SUIT, game.suit > 0 ? 1 : 0);
        view.set(Develop.LOOK, look);
        flashed = flash;
    }

    private static float[] lamp(float x, float y, float z, float[] colour, float strength, float size) {
        float s = LAMP * strength;
        return new float[] {x, y, z, colour[0] * s, colour[1] * s, colour[2] * s, size};
    }

    private static float between(float a, float b, float part) {
        return Math.abs(a - b) > 64 ? b : a + (b - a) * part;
    }
}
