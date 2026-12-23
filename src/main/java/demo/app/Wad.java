package demo.app;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.concurrent.ConcurrentHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** A file with everything that such a game needs: levels, pictures, sounds. */
final class Wad {

    /** @param pixels 0xAARRGGBB, row after row. @param left, top where the picture is held, for things and weapons */
    record Picture(String name, int width, int height, int left, int top, int[] pixels) {
    }

    private record Lump(String name, int at, int size) {
    }

    private final ByteBuffer data;
    private final List<Lump> lumps = new ArrayList<>();
    private final Map<String, Integer> last = new ConcurrentHashMap<>();
    private final int[] palette = new int[256];
    private final Map<String, int[]> textures = new ConcurrentHashMap<>(); // where in which lump each is described
    private final List<ByteBuffer> tables = new ArrayList<>();
    private final String[] patches;
    private final Map<String, Picture> cache = new ConcurrentHashMap<>();
    private final Map<String, Picture> patchCache = new ConcurrentHashMap<>(); // of its own: textures are made of patches

    Wad(Path file) throws IOException {
        data = ByteBuffer.wrap(Files.readAllBytes(file)).order(ByteOrder.LITTLE_ENDIAN);
        int count = data.getInt(4);
        int at = data.getInt(8);
        for (int i = 0; i < count; i++, at += 16) {
            var lump = new Lump(name(data, at + 8), data.getInt(at), data.getInt(at + 4));
            last.put(lump.name, i);
            lumps.add(lump);
        }
        var colours = lump("PLAYPAL");
        for (int i = 0; i < 256; i++) {
            palette[i] = 0xff000000 | (colours.get(3 * i) & 0xff) << 16 | (colours.get(3 * i + 1) & 0xff) << 8 | colours.get(3 * i + 2) & 0xff;
        }
        var names = lump("PNAMES");
        patches = new String[names.getInt(0)];
        for (int i = 0; i < patches.length; i++) {
            patches[i] = name(names, 4 + 8 * i);
        }
        for (String table : new String[] {"TEXTURE1", "TEXTURE2"}) {
            if (has(table)) {
                var t = lump(table);
                tables.add(t);
                for (int i = 0; i < t.getInt(0); i++) {
                    int offset = t.getInt(4 + 4 * i);
                    textures.putIfAbsent(name(t, offset), new int[] {tables.size() - 1, offset});
                }
            }
        }
    }

    private static String name(ByteBuffer from, int at) {
        var bytes = new byte[8];
        from.get(at, bytes);
        int length = 0;
        while (length < 8 && bytes[length] != 0) {
            length++;
        }
        return new String(bytes, 0, length, StandardCharsets.ISO_8859_1).toUpperCase(Locale.ROOT);
    }

    static String name(ByteBuffer from, int at, boolean wall) {
        String name = name(from, at);
        return wall && name.equals("-") ? "" : name;
    }

    boolean has(String name) {
        return last.containsKey(name);
    }

    ByteBuffer lump(String name) {
        Integer i = last.get(name);
        if (i == null) {
            throw new IllegalArgumentException("not in the WAD: " + name);
        }
        return slice(lumps.get(i));
    }

    /** One of the lumps that follow the name of a level. */
    ByteBuffer lump(String level, String name) {
        for (int i = last.get(level) + 1; i < lumps.size(); i++) {
            if (lumps.get(i).name.equals(name)) {
                return slice(lumps.get(i));
            }
        }
        throw new IllegalArgumentException(level + " has no " + name);
    }

    private ByteBuffer slice(Lump lump) {
        return data.slice(lump.at, lump.size).order(ByteOrder.LITTLE_ENDIAN);
    }

    List<String> names(String prefix) {
        return lumps.stream().map(Lump::name).filter(n -> n.startsWith(prefix)).distinct().toList();
    }

    /** A picture made of columns, with holes. */
    Picture patch(String name) {
        return patchCache.computeIfAbsent(name, _ -> {
            var p = lump(name);
            int width = p.getShort(0);
            int height = p.getShort(2);
            var pixels = new int[width * height];
            for (int x = 0; x < width; x++) {
                int at = p.getInt(8 + 4 * x);
                for (int top = p.get(at) & 0xff; top != 255; top = p.get(at) & 0xff) {
                    int length = p.get(at + 1) & 0xff;
                    for (int y = 0; y < length && top + y < height; y++) {
                        pixels[(top + y) * width + x] = palette[p.get(at + 3 + y) & 0xff];
                    }
                    at += length + 4;
                }
            }
            return new Picture(name, width, height, p.getShort(4), p.getShort(6), pixels);
        });
    }

    boolean hasTexture(String name) {
        return textures.containsKey(name);
    }

    /** A wall: patches laid over each other. */
    Picture texture(String name) {
        return cache.computeIfAbsent("T" + name, _ -> {
            int[] where = textures.get(name);
            var t = tables.get(where[0]);
            int width = t.getShort(where[1] + 12);
            int height = t.getShort(where[1] + 14);
            var pixels = new int[width * height];
            int count = t.getShort(where[1] + 20);
            for (int i = 0, at = where[1] + 22; i < count; i++, at += 10) {
                String patch = patches[t.getShort(at + 4)];
                if (!has(patch)) {
                    continue;
                }
                var p = patch(patch);
                for (int y = Math.max(0, -t.getShort(at + 2)); y < p.height && y + t.getShort(at + 2) < height; y++) {
                    for (int x = Math.max(0, -t.getShort(at)); x < p.width && x + t.getShort(at) < width; x++) {
                        int colour = p.pixels[y * p.width + x];
                        if (colour != 0) {
                            pixels[(y + t.getShort(at + 2)) * width + x + t.getShort(at)] = colour;
                        }
                    }
                }
            }
            return new Picture(name, width, height, 0, 0, pixels);
        });
    }

    /** A floor or a ceiling: 64 x 64. */
    Picture flat(String name) {
        return cache.computeIfAbsent("F" + name, _ -> {
            var f = lump(name);
            var pixels = new int[64 * 64];
            for (int i = 0; i < pixels.length; i++) {
                pixels[i] = palette[f.get(i) & 0xff];
            }
            return new Picture(name, 64, 64, 0, 0, pixels);
        });
    }
}
