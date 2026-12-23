package demo.app;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** A level as the WAD has it, and as the GPU wants it: a grid of squares, each with the walls that touch it. */
final class Level {

    static final String SKY = "F_SKY1";
    static final int CELL = 64;

    static final class Sector {
        float floor;
        float ceiling;
        String floorFlat;
        String ceilingFlat;
        int light;
        int special;
        int tag;
        final List<Line> lines = new ArrayList<>();
    }

    static final class Side {
        float x;
        float y;
        String upper;
        String lower;
        String middle;
        Sector sector;
    }

    static final class Line {
        int number;
        float x;
        float y;
        float dx;
        float dy;
        int flags;
        int special;
        int tag;
        Side front;
        Side back; // null: a solid wall
    }

    record Thing(float x, float y, float angle, int type, int flags) {
    }

    final String name;
    final List<Sector> sectors = new ArrayList<>();
    final List<Line> lines = new ArrayList<>();
    final List<Thing> things = new ArrayList<>();
    final Map<Sector, Integer> numbers = new HashMap<>();
    final float left;
    final float bottom;
    final int columns;
    final int rows;
    final List<List<Line>> cells = new ArrayList<>();

    Level(Wad wad, String name) {
        this.name = name;
        var s = wad.lump(name, "SECTORS");
        for (int at = 0; at + 26 <= s.capacity(); at += 26) {
            var sector = new Sector();
            sector.floor = s.getShort(at);
            sector.ceiling = s.getShort(at + 2);
            sector.floorFlat = Wad.name(s, at + 4, false);
            sector.ceilingFlat = Wad.name(s, at + 12, false);
            sector.light = s.getShort(at + 20);
            sector.special = s.getShort(at + 22);
            sector.tag = s.getShort(at + 24);
            numbers.put(sector, sectors.size());
            sectors.add(sector);
        }
        var d = wad.lump(name, "SIDEDEFS");
        var sides = new ArrayList<Side>();
        for (int at = 0; at + 30 <= d.capacity(); at += 30) {
            var side = new Side();
            side.x = d.getShort(at);
            side.y = d.getShort(at + 2);
            side.upper = Wad.name(d, at + 4, true);
            side.lower = Wad.name(d, at + 12, true);
            side.middle = Wad.name(d, at + 20, true);
            side.sector = sectors.get(d.getShort(at + 28));
            sides.add(side);
        }
        var v = wad.lump(name, "VERTEXES");
        var l = wad.lump(name, "LINEDEFS");
        float minX = Float.MAX_VALUE;
        float minY = Float.MAX_VALUE;
        float maxX = -Float.MAX_VALUE;
        float maxY = -Float.MAX_VALUE;
        for (int at = 0; at + 14 <= l.capacity(); at += 14) {
            int a = 4 * (l.getShort(at) & 0xffff);
            int b = 4 * (l.getShort(at + 2) & 0xffff);
            var line = new Line();
            line.x = v.getShort(a);
            line.y = v.getShort(a + 2);
            line.dx = v.getShort(b) - line.x;
            line.dy = v.getShort(b + 2) - line.y;
            line.flags = l.getShort(at + 4);
            line.special = l.getShort(at + 6);
            line.tag = l.getShort(at + 8);
            int front = l.getShort(at + 10) & 0xffff;
            int back = l.getShort(at + 12) & 0xffff;
            if (front == 0xffff || line.dx == 0 && line.dy == 0) {
                continue;
            }
            line.front = sides.get(front);
            line.back = back == 0xffff ? null : sides.get(back);
            line.number = lines.size();
            lines.add(line);
            line.front.sector.lines.add(line);
            if (line.back != null && line.back.sector != line.front.sector) {
                line.back.sector.lines.add(line);
            }
            minX = Math.min(minX, Math.min(line.x, line.x + line.dx));
            maxX = Math.max(maxX, Math.max(line.x, line.x + line.dx));
            minY = Math.min(minY, Math.min(line.y, line.y + line.dy));
            maxY = Math.max(maxY, Math.max(line.y, line.y + line.dy));
        }
        var t = wad.lump(name, "THINGS");
        for (int at = 0; at + 10 <= t.capacity(); at += 10) {
            things.add(new Thing(t.getShort(at), t.getShort(at + 2), (float) Math.toRadians(t.getShort(at + 4)), t.getShort(at + 6), t.getShort(at + 8)));
        }
        left = minX - CELL;
        bottom = minY - CELL;
        columns = (int) ((maxX - left) / CELL) + 2;
        rows = (int) ((maxY - bottom) / CELL) + 2;
        for (int i = 0; i < columns * rows; i++) {
            cells.add(new ArrayList<>());
        }
        for (Line line : lines) {
            int x0 = column(Math.min(line.x, line.x + line.dx) - 0.5f);
            int x1 = column(Math.max(line.x, line.x + line.dx) + 0.5f);
            int y0 = row(Math.min(line.y, line.y + line.dy) - 0.5f);
            int y1 = row(Math.max(line.y, line.y + line.dy) + 0.5f);
            for (int y = y0; y <= y1; y++) {
                for (int x = x0; x <= x1; x++) {
                    // how far the corners of the square are on either side of the line
                    float cx = left + (x + 0.5f) * CELL - line.x;
                    float cy = bottom + (y + 0.5f) * CELL - line.y;
                    float reach = (CELL / 2f + 0.5f) * (Math.abs(line.dx) + Math.abs(line.dy));
                    if (Math.abs(line.dx * cy - line.dy * cx) <= reach) {
                        cells.get(y * columns + x).add(line);
                    }
                }
            }
        }
    }

    int column(float x) {
        return Math.clamp((int) ((x - left) / CELL), 0, columns - 1);
    }

    int row(float y) {
        return Math.clamp((int) ((y - bottom) / CELL), 0, rows - 1);
    }

    /** The sector around a point: that of the nearest wall straight to the right, on the side that faces the point. */
    Sector at(float x, float y) {
        float best = Float.MAX_VALUE;
        Side side = null;
        float py = y + 0.013f; // not through a corner
        for (int c = column(x); c < columns; c++) {
            for (Line line : cells.get(row(py) * columns + c)) {
                float s = (py - line.y) / line.dy;
                if (line.dy != 0 && s >= 0 && s <= 1) {
                    float distance = line.x + s * line.dx - x;
                    if (distance >= 0 && distance < best) {
                        best = distance;
                        side = line.dy > 0 ? line.back : line.front;
                    }
                }
            }
            if (best <= left + (c + 1) * CELL - x) {
                break;
            }
        }
        return side == null ? null : side.sector;
    }
}
