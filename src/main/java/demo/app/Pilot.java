package demo.app;

import java.util.ArrayDeque;
import java.util.Arrays;

import demo.app.Level.Line;

/** Plays by itself: goes to the nearest monster, shoots what it sees, and leaves when nobody is left that it can reach. */
final class Pilot {

    private static final int CELL = 16;
    private static final int[] ASIDE = {1, 0, -1, 0, 1, 1, -1, -1};
    private static final int[] AHEAD = {0, 1, 0, -1, 1, -1, 1, -1};

    private final Game game;
    private final Level level;
    private final int columns;
    private final int rows;
    private final boolean[] free; // there is room for the player between the walls
    private final int[] from;
    private Line exit;
    private int[] way = {}; // cells, from the player on
    private int tics;
    private int stuck;
    private float lastX;
    private float lastY;

    Pilot(Game game) {
        this.game = game;
        level = game.level;
        columns = level.columns * Level.CELL / CELL;
        rows = level.rows * Level.CELL / CELL;
        free = new boolean[columns * rows];
        from = new int[columns * rows];
        Arrays.fill(free, true);
        for (var line : level.lines) {
            var rule = Machines.rule(line);
            if (exit == null && rule != null && rule.does().equals("exit")) {
                exit = line;
            }
            if (line.back != null && (line.flags & 1) == 0) {
                continue;
            }
            float r = game.player.radius + 1;
            for (int row = row(Math.min(line.y, line.y + line.dy) - r); row <= row(Math.max(line.y, line.y + line.dy) + r); row++) {
                for (int column = column(Math.min(line.x, line.x + line.dx) - r); column <= column(Math.max(line.x, line.x + line.dx) + r); column++) {
                    float x = x(column);
                    float y = y(row);
                    if (column >= 0 && row >= 0 && column < columns && row < rows && Math.max(line.x, line.x + line.dx) > x - r && Math.min(line.x, line.x + line.dx) < x + r
                            && Math.max(line.y, line.y + line.dy) > y - r && Math.min(line.y, line.y + line.dy) < y + r
                            && Math.abs(line.dx * (y - line.y) - line.dy * (x - line.x)) < r * (Math.abs(line.dx) + Math.abs(line.dy))) {
                        free[row * columns + column] = false;
                    }
                }
            }
        }
    }

    private int column(float x) {
        return (int) Math.floor((x - level.left) / CELL);
    }

    private int row(float y) {
        return (int) Math.floor((y - level.bottom) / CELL);
    }

    private float x(int column) {
        return level.left + (column + 0.5f) * CELL;
    }

    private float y(int row) {
        return level.bottom + (row + 0.5f) * CELL;
    }

    Game.Input input() {
        tics++;
        var player = game.player;
        Game.Body enemy = null;
        float near = 1300;
        for (var body : game.bodies) {
            float distance = (float) Math.hypot(body.x - player.x, body.y - player.y);
            if (body.monster != null && body.health > 0 && distance < near && game.sees(player, body)) {
                near = distance;
                enemy = body;
            }
        }
        if (tics % 12 == 1) {
            way = search();
        }
        boolean use = false;
        float angle = player.angle;
        boolean forward = false;
        if (way.length > 0) {
            int next = way[Math.min(way.length - 1, 3)];
            for (int cell : way) { // forget what lies behind
                if (Math.hypot(x(cell % columns) - player.x, y(cell / columns) - player.y) < 40) {
                    next = cell;
                }
            }
            angle = (float) Math.atan2(y(next / columns) - player.y, x(next % columns) - player.x);
            forward = true;
        } else if (enemy == null) {
            angle += 0.4f;
            forward = tics % 90 < 50;
        }
        boolean moved = Math.hypot(player.x - lastX, player.y - lastY) > 1;
        stuck = moved || enemy != null ? 0 : stuck + 1;
        lastX = player.x;
        lastY = player.y;
        if (stuck > 3) { // a door, most likely
            use = tics % 8 == 0;
        }
        boolean fire = false;
        boolean left = false;
        boolean right = stuck > 70 && tics % 60 < 20;
        if (enemy != null) {
            angle = (float) Math.atan2(enemy.y - player.y, enemy.x - player.x);
            fire = Math.abs(Math.IEEEremainder(angle - player.angle, 2 * Math.PI)) < 0.05 + 12 / near;
            left = tics / 22 % 2 == 0;
            right = !left;
            forward = near > 420;
        }
        float turn = (float) Math.IEEEremainder(player.angle - angle, 2 * Math.PI);
        forward &= Math.abs(turn) < 0.7f;
        int weapon = game.has[2] && game.ammo.get("shells") > 0 ? 2 : game.has[3] && game.ammo.get("bullets") > 0 ? 3 : -1;
        return new Game.Input(forward, false, left, right, fire, use, enemy == null, Math.clamp(turn * 0.22f, -0.16f, 0.16f), game.pitch * 0.2f, game.weapon == weapon ? -1 : weapon);
    }

    /** The shortest way to somebody alive, else to the exit. */
    private int[] search() {
        var player = game.player;
        int start = nearest(player.x, player.y);
        if (start < 0) {
            return new int[0];
        }
        var goals = new boolean[free.length];
        for (var body : game.bodies) {
            if (body.monster != null && body.health > 0) {
                int cell = nearest(body.x, body.y);
                if (cell >= 0) {
                    goals[cell] = true;
                }
            }
        }
        Arrays.fill(from, -1);
        from[start] = start;
        var next = new ArrayDeque<Integer>();
        next.add(start);
        int found = -1;
        int leave = -1;
        float closest = 70;
        while (!next.isEmpty() && found < 0) {
            int cell = next.remove();
            int column = cell % columns;
            int row = cell / columns;
            if (goals[cell]) {
                found = cell;
            }
            if (exit != null) {
                float distance = (float) Math.hypot(x(column) - exit.x - exit.dx / 2, y(row) - exit.y - exit.dy / 2);
                if (distance < closest) {
                    closest = distance;
                    leave = cell;
                }
            }
            var here = level.at(x(column), y(row));
            for (int i = 0; i < 8; i++) {
                int c = column + ASIDE[i];
                int r = row + AHEAD[i];
                int other = r * columns + c;
                if (c < 0 || r < 0 || c >= columns || r >= rows || from[other] >= 0 || !free[other]) {
                    continue;
                }
                var there = level.at(x(c), y(r));
                if (there == null || here != null && there != here && !(there.floor - here.floor <= 24 && (door(there) || Math.min(here.ceiling, there.ceiling) - Math.max(here.floor, there.floor) >= 56 || door(here)))) {
                    continue;
                }
                from[other] = cell;
                next.add(other);
            }
        }
        int goal = found >= 0 ? found : leave;
        if (goal < 0) {
            return new int[0];
        }
        int length = 0;
        for (int cell = goal; cell != start; cell = from[cell]) {
            length++;
        }
        var way = new int[length];
        for (int cell = goal; cell != start; cell = from[cell]) {
            way[--length] = cell;
        }
        return way;
    }

    private boolean door(Level.Sector sector) {
        for (var line : sector.lines) {
            var rule = Machines.rule(line);
            if (line.back != null && line.back.sector == sector && rule != null && (rule.does().equals("door") || rule.does().equals("open"))) {
                return rule.key() < 0 || game.keys[rule.key()];
            }
        }
        return false;
    }

    private int nearest(float x, float y) {
        int best = -1;
        double distance = 60;
        for (int row = Math.max(row(y) - 2, 0); row <= Math.min(row(y) + 2, rows - 1); row++) {
            for (int column = Math.max(column(x) - 2, 0); column <= Math.min(column(x) + 2, columns - 1); column++) {
                double d = Math.hypot(x(column) - x, y(row) - y);
                if (free[row * columns + column] && d < distance) {
                    distance = d;
                    best = row * columns + column;
                }
            }
        }
        return best;
    }
}
