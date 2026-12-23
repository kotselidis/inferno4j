package demo.app;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import uk.ac.manchester.tornado.api.types.arrays.FloatArray;
import uk.ac.manchester.tornado.api.types.arrays.IntArray;

/** A level, laid out for the kernels in {@link Trace}. */
final class World {

    static final int MOST_THINGS = 1024;
    private static final int MOST_PLACES = 16 * MOST_THINGS;
    private static final Pattern GLOWS = Pattern.compile("NUKAGE.*|LAVA.*|.*LITE.*|FIRE.*|ROCKRED.*|SLADRIP.*|TLITE.*|CEIL1_[23]|CEIL3_[46]|FLOOR1_7|FLAT2|FLAT17|FLAT22|GATE.*|COMP.*|EXITSIGN|EXIT.*|SW[12].*|BLOOD.*|FLOOR7_2");

    private static final String[][] FLOWS = {{"NUKAGE1", "NUKAGE2", "NUKAGE3"}, {"FWATER1", "FWATER2", "FWATER3", "FWATER4"}, {"LAVA1", "LAVA2", "LAVA3", "LAVA4"}, {"BLOOD1", "BLOOD2", "BLOOD3"}};

    final Level level;
    final IntArray map;
    final FloatArray walls;
    final FloatArray sectors;
    final IntArray texels;
    final FloatArray things = new FloatArray(Trace.THING * MOST_THINGS);
    final IntArray crowd;
    private final Map<String, Integer> numbers = new HashMap<>();
    private final List<Wad.Picture> pictures = new ArrayList<>();
    private final Map<Integer, Integer> moved = new HashMap<>();
    private final Wad wad;

    World(Wad wad, Level level, List<String> sprites) {
        this.wad = wad;
        this.level = level;
        int count = level.lines.size();
        var ints = new ArrayList<Integer>();
        for (var line : level.lines) {
            ints.add(level.numbers.get(line.front.sector));
            ints.add(line.back == null ? -1 : level.numbers.get(line.back.sector));
            ints.add(line.flags);
            for (var side : new Level.Side[] {line.front, line.back}) {
                ints.add(side == null ? -1 : wall(side.upper));
                ints.add(side == null ? -1 : wall(side.lower));
                ints.add(side == null ? -1 : wall(side.middle));
                ints.add(side == null ? 0 : (int) side.x);
                ints.add(side == null ? 0 : (int) side.y);
            }
        }
        for (var sector : level.sectors) {
            flat(sector.floorFlat);
            flat(sector.ceilingFlat);
        }
        for (var name : new ArrayList<>(numbers.keySet())) {
            for (String[] flow : FLOWS) {
                if (name.startsWith("F") && List.of(flow).contains(name.substring(1))) {
                    List.of(flow).forEach(this::flat);
                }
            }
            if (name.startsWith("TSW")) {
                wall(Machines.flip(name.substring(1)));
            }
        }
        int sky = wall("SKY1");
        sprites.forEach(this::sprite);
        walls = new FloatArray(4 * count);
        for (int i = 0; i < count; i++) {
            var line = level.lines.get(i);
            walls.set(4 * i, line.x);
            walls.set(4 * i + 1, line.y);
            walls.set(4 * i + 2, line.dx);
            walls.set(4 * i + 3, line.dy);
        }
        int cellsAt = Trace.HEADER + ints.size();
        int lists = cellsAt + level.cells.size() + 1;
        int places = level.cells.stream().mapToInt(List::size).sum();
        int picturesAt = lists + places;
        map = new IntArray(picturesAt + Trace.PICTURE * pictures.size());
        map.set(Trace.COLUMNS, level.columns);
        map.set(Trace.ROWS, level.rows);
        map.set(Trace.WALLS, Trace.HEADER);
        map.set(Trace.CELLS, cellsAt);
        map.set(Trace.PICTURES, picturesAt);
        map.set(Trace.SKY, sky);
        for (int i = 0; i < ints.size(); i++) {
            map.set(Trace.HEADER + i, ints.get(i));
        }
        int at = lists;
        for (int i = 0; i < level.cells.size(); i++) {
            map.set(cellsAt + i, at);
            for (var line : level.cells.get(i)) {
                map.set(at++, line.number);
            }
        }
        map.set(cellsAt + level.cells.size(), at);
        texels = new IntArray(pictures.stream().mapToInt(p -> p.pixels().length).sum());
        int dot = 0;
        for (int i = 0; i < pictures.size(); i++) {
            var picture = pictures.get(i);
            map.set(picturesAt + Trace.PICTURE * i, dot);
            map.set(picturesAt + Trace.PICTURE * i + 1, picture.width());
            map.set(picturesAt + Trace.PICTURE * i + 2, picture.height());
            map.set(picturesAt + Trace.PICTURE * i + 3, GLOWS.matcher(picture.name()).matches() ? 512 : 0);
            for (int pixel : picture.pixels()) {
                texels.set(dot++, pixel);
            }
        }
        sectors = new FloatArray(Trace.SECTOR * level.sectors.size());
        crowd = new IntArray(level.cells.size() + 1 + MOST_PLACES);
        moveSectors();
        gather(List.of());
    }

    private int add(String key, Wad.Picture picture) {
        numbers.put(key, pictures.size());
        pictures.add(picture);
        return pictures.size() - 1;
    }

    private int wall(String name) {
        Integer known = numbers.get("T" + name);
        return known != null ? known : wad.hasTexture(name) ? add("T" + name, wad.texture(name)) : -1;
    }

    private int flat(String name) {
        Integer known = numbers.get("F" + name);
        return known != null ? known : name.equals(Level.SKY) || !wad.has(name) ? -1 : add("F" + name, wad.flat(name));
    }

    int sprite(String name) {
        Integer known = numbers.get("P" + name);
        return known != null ? known : add("P" + name, wad.patch(name));
    }

    Wad.Picture picture(int number) {
        return pictures.get(number);
    }

    /** Switches show whether they are on, and liquids flow. */
    void moveWalls(int tics) {
        for (var line : level.lines) {
            if (line.special != 0) {
                for (int side = 0; side < (line.back == null ? 1 : 2); side++) {
                    int at = Trace.HEADER + Trace.WALL * line.number + 3 + 5 * side;
                    var it = side == 0 ? line.front : line.back;
                    map.set(at, wall(it.upper));
                    map.set(at + 1, wall(it.lower));
                    map.set(at + 2, wall(it.middle));
                }
            }
        }
        for (String[] flow : FLOWS) {
            for (int i = 0; i < flow.length; i++) {
                if (numbers.get("F" + flow[i]) instanceof Integer from && numbers.get("F" + flow[(i + tics / 8) % flow.length]) instanceof Integer to) {
                    moved.put(from, to);
                }
            }
        }
    }

    /** Doors and lifts move, lights flicker. */
    void moveSectors() {
        for (int i = 0; i < level.sectors.size(); i++) {
            var sector = level.sectors.get(i);
            sectors.set(Trace.SECTOR * i, sector.floor);
            sectors.set(Trace.SECTOR * i + 1, sector.ceiling);
            sectors.set(Trace.SECTOR * i + 2, sector.light / 255f);
            sectors.set(Trace.SECTOR * i + 3, moved.getOrDefault(flat(sector.floorFlat), flat(sector.floorFlat)));
            sectors.set(Trace.SECTOR * i + 4, flat(sector.ceilingFlat));
        }
    }

    /** @param mirrored whether the picture is shown the other way round */
    record Seen(float x, float y, float z, int picture, boolean mirrored, float glow) {
    }

    /** Puts all things into the squares that they touch. */
    void gather(List<Seen> seen) {
        int cells = level.cells.size();
        int count = Math.min(seen.size(), MOST_THINGS);
        var squares = new int[count][];
        var sizes = new int[cells + 1];
        for (int i = 0; i < count; i++) {
            var thing = seen.get(i);
            var picture = pictures.get(thing.picture);
            float left = thing.mirrored ? picture.left() - picture.width() : -picture.left();
            int at = Trace.THING * i;
            things.set(at, thing.x);
            things.set(at + 1, thing.y);
            things.set(at + 2, thing.z + picture.top() - picture.height());
            things.set(at + 3, left);
            things.set(at + 4, thing.mirrored ? -1 : 1);
            things.set(at + 6, thing.picture);
            things.set(at + 7, thing.glow);
            float reach = Math.max(-left, left + picture.width());
            int x0 = level.column(thing.x - reach);
            int x1 = level.column(thing.x + reach);
            int y0 = level.row(thing.y - reach);
            int y1 = level.row(thing.y + reach);
            squares[i] = new int[(x1 - x0 + 1) * (y1 - y0 + 1)];
            int n = 0;
            for (int y = y0; y <= y1; y++) {
                for (int x = x0; x <= x1; x++) {
                    squares[i][n++] = y * level.columns + x;
                    sizes[y * level.columns + x]++;
                }
            }
        }
        int at = cells + 1;
        for (int i = 0; i <= cells; i++) {
            int size = sizes[i];
            crowd.set(i, at);
            sizes[i] = at;
            at += size;
        }
        for (int i = 0; i < count; i++) {
            for (int square : squares[i]) {
                if (sizes[square] < crowd.getSize()) {
                    crowd.set(sizes[square]++, i);
                }
            }
        }
    }
}
