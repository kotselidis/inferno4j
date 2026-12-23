package demo.app;

import uk.ac.manchester.tornado.api.KernelContext;
import uk.ac.manchester.tornado.api.math.TornadoMath;
import uk.ac.manchester.tornado.api.types.arrays.FloatArray;
import uk.ac.manchester.tornado.api.types.arrays.IntArray;

/**
 * Follows light through a level. A level is flat: walls that stand on a map, and sectors between them with one floor and one
 * ceiling. So a ray only has to walk over the map, square by square. The first wall that it cannot pass tells everything: if the ray is below
 * the floor or above the ceiling there, it has met that plane on the way; if not, it has met the wall.
 */
final class Trace {

    // the map, in ints: a header, then the walls, the squares, and the pictures
    static final int COLUMNS = 0;
    static final int ROWS = 1;
    static final int WALLS = 2; // where each part begins
    static final int CELLS = 3;
    static final int PICTURES = 4;
    static final int SKY = 5; // picture
    static final float STRETCH = 1 / 1.2f; // the pictures were made for dots higher than wide
    static final int HEADER = 8;
    static final int WALL = 13; // front sector, back sector, flags, then for each side: upper, lower, middle, x, y
    static final int PICTURE = 4; // first dot, width, height, how much it glows in 1/256
    static final int UPPER_UNPEGGED = 8;
    static final int LOWER_UNPEGGED = 16;

    static final int SECTOR = 5; // floor, ceiling, light, picture of the floor, of the ceiling (-1: the sky)
    static final int THING = 8; // x, y, bottom, left edge, width, height, picture, how bright by itself
    static final int LIGHT = 7; // x, y, z, red, green, blue, radius
    static final int LIGHTS = 32;

    // the view
    static final int X = 0;
    static final int Y = 1;
    static final int Z = 2;
    static final int COS = 3;
    static final int SIN = 4;
    static final int PITCH = 5;
    static final int LENS = 6; // half the width of the picture, at distance 1
    static final int FRAME = 7;
    static final int LIGHT_COUNT = 8;
    static final int MAP_LEFT = 9;
    static final int MAP_BOTTOM = 10;
    static final int VIEW = 17;

    // what a ray has met
    static final int T = 0;
    static final int NX = 1;
    static final int NY = 2;
    static final int NZ = 3;
    static final int RED = 4; // of the surface
    static final int GREEN = 5;
    static final int BLUE = 6;
    static final int BRIGHT = 7; // light of the sector
    static final int GLOW = 8; // light of its own
    static final int HIT = 9;

    static final float FAR = 1e9f;

    private Trace() {
    }

    /**
     * One ray. Its answer goes to {@code hit} from {@code at}.
     *
     * @param things
     *     whether it can meet things, or only walls
     */
    static void ray(IntArray map, FloatArray walls, FloatArray sectors, IntArray texels, FloatArray things, IntArray crowd, FloatArray view, FloatArray hit, int at,
            float ox, float oy, float oz, float dx, float dy, float dz, float limit) {
        int columns = map.get(COLUMNS);
        int rows = map.get(ROWS);
        int wallsAt = map.get(WALLS);
        int cellsAt = map.get(CELLS);
        int picturesAt = map.get(PICTURES);
        float left = view.get(MAP_LEFT);
        float bottom = view.get(MAP_BOTTOM);
        float size = Level.CELL;
        if (TornadoMath.abs(dx) < 1e-6f) {
            dx = 1e-6f;
        }
        if (TornadoMath.abs(dy) < 1e-6f) {
            dy = 1e-6f;
        }
        int cx = (int) ((ox - left) / size);
        int cy = (int) ((oy - bottom) / size);
        int stepX = dx > 0 ? 1 : -1;
        int stepY = dy > 0 ? 1 : -1;
        float perX = TornadoMath.abs(size / dx);
        float perY = TornadoMath.abs(size / dy);
        float nextX = (left + (cx + (dx > 0 ? 1 : 0)) * size - ox) / dx;
        float nextY = (bottom + (cy + (dy > 0 ? 1 : 0)) * size - oy) / dy;
        float flat = 1 / TornadoMath.sqrt(dx * dx + dy * dy);
        float best = limit;
        int bestWall = -1;
        int bestThing = -1;
        int bestColour = 0;
        boolean going = cx >= 0 && cy >= 0 && cx < columns && cy < rows;
        while (going) {
            int cell = cellsAt + cy * columns + cx;
            int end = map.get(cell + 1);
            for (int i = map.get(cell); i < end; i++) {
                int wall = map.get(i);
                float ex = walls.get(4 * wall + 2);
                float ey = walls.get(4 * wall + 3);
                float px = walls.get(4 * wall) - ox;
                float py = walls.get(4 * wall + 1) - oy;
                float turn = dx * ey - dy * ex;
                float t = (px * ey - py * ex) / turn;
                float s = (px * dy - py * dx) / turn;
                if (turn != 0 && t > 0.01f && t < best && s >= 0 && s <= 1) {
                    int info = wallsAt + WALL * wall;
                    int back = map.get(info + 1);
                    boolean stops = back < 0;
                    int colour = 0;
                    if (!stops) {
                        int front = map.get(info);
                        float z = oz + dz * t;
                        float floor = TornadoMath.max(sectors.get(SECTOR * front), sectors.get(SECTOR * back));
                        float ceiling = TornadoMath.min(sectors.get(SECTOR * front + 1), sectors.get(SECTOR * back + 1));
                        stops = z <= floor || z >= ceiling;
                        int side = info + (turn < 0 ? 3 : 8);
                        int grille = map.get(side + 2);
                        if (!stops && grille >= 0) {
                            int picture = picturesAt + PICTURE * grille;
                            int width = map.get(picture + 1);
                            int height = map.get(picture + 2);
                            float length = TornadoMath.sqrt(ex * ex + ey * ey);
                            int u = (int) TornadoMath.floor((turn < 0 ? s : 1 - s) * length) + map.get(side + 3);
                            float top = (map.get(info + 2) & LOWER_UNPEGGED) != 0 ? floor + height : ceiling;
                            int v = (int) TornadoMath.floor(top + map.get(side + 4) - z);
                            if (v >= 0 && v < height) {
                                u = u % width;
                                u = u < 0 ? u + width : u;
                                colour = texels.get(map.get(picture) + v * width + u);
                                stops = colour != 0;
                            }
                        }
                    }
                    if (stops) {
                        best = t;
                        bestWall = wall;
                        bestThing = -1;
                        bestColour = colour;
                    }
                }
            }
            int crowdEnd = crowd.get(cy * columns + cx + 1);
            for (int i = crowd.get(cy * columns + cx); i < crowdEnd; i++) {
                int thing = THING * crowd.get(i);
                float px = things.get(thing) - ox;
                float py = things.get(thing + 1) - oy;
                float t = (px * dx + py * dy) * flat * flat; // it always turns its flat side to the ray
                if (t > 0.5f && t < best) {
                    float across = (px * dy - py * dx) * flat;
                    int picture = picturesAt + PICTURE * (int) things.get(thing + 6);
                    int width = map.get(picture + 1);
                    int height = map.get(picture + 2);
                    int u = (int) TornadoMath.floor(-across - things.get(thing + 3));
                    u = things.get(thing + 4) < 0 ? width - 1 - u : u; // mirrored
                    int v = height - 1 - (int) TornadoMath.floor(oz + dz * t - things.get(thing + 2));
                    if (u >= 0 && u < width && v >= 0 && v < height) {
                        int colour = texels.get(map.get(picture) + v * width + u);
                        if (colour != 0) {
                            best = t;
                            bestThing = thing;
                            bestWall = -1;
                            bestColour = colour;
                        }
                    }
                }
            }
            float leave = TornadoMath.min(nextX, nextY);
            if (nextX < nextY) {
                cx += stepX;
                nextX += perX;
            } else {
                cy += stepY;
                nextY += perY;
            }
            going = best > leave && cx >= 0 && cy >= 0 && cx < columns && cy < rows;
        }

        // what is there
        float nx = 0;
        float ny = 0;
        float nz = 0;
        float bright = 0;
        float glow = 0;
        int colour = 0;
        boolean sky = false;
        int glowing = -1;
        if (bestThing >= 0) {
            nx = -dx * flat;
            ny = -dy * flat;
            colour = bestColour;
            bright = 0.5f;
            glow = things.get(bestThing + 7);
        } else if (bestWall >= 0) {
            int info = wallsAt + WALL * bestWall;
            float ex = walls.get(4 * bestWall + 2);
            float ey = walls.get(4 * bestWall + 3);
            boolean fromFront = dx * ey - dy * ex < 0;
            int near = fromFront ? map.get(info) : map.get(info + 1);
            int far = fromFront ? map.get(info + 1) : map.get(info);
            if (near < 0) { // the back of a wall that has none: outside of the level
                near = far;
                far = -1;
            }
            float floor = sectors.get(SECTOR * near);
            float ceiling = sectors.get(SECTOR * near + 1);
            float z = oz + dz * best;
            bright = sectors.get(SECTOR * near + 2);
            if (z <= floor || z >= ceiling) {
                boolean up = z >= ceiling;
                best = ((up ? ceiling : floor) - oz) / dz;
                nz = up ? -1 : 1;
                int number = (int) sectors.get(SECTOR * near + (up ? 4 : 3));
                sky = number < 0;
                if (!sky) {
                    int picture = picturesAt + PICTURE * number;
                    int u = (int) TornadoMath.floor(ox + dx * best) & 63;
                    int v = -1 - (int) TornadoMath.floor(oy + dy * best) & 63;
                    colour = texels.get(map.get(picture) + v * 64 + u);
                    glowing = picture;
                }
            } else {
                float length = TornadoMath.sqrt(ex * ex + ey * ey);
                float facing = fromFront ? 1 : -1;
                nx = facing * ey / length;
                ny = -facing * ex / length;
                colour = bestColour;
                if (colour == 0) {
                    float px = walls.get(4 * bestWall) - ox;
                    float py = walls.get(4 * bestWall + 1) - oy;
                    float s = (px * dy - py * dx) / (dx * ey - dy * ex);
                    int side = info + (fromFront ? 3 : 8);
                    int flags = map.get(info + 2);
                    int number = map.get(side + 2);
                    float top = (flags & LOWER_UNPEGGED) != 0 && number >= 0 ? floor + map.get(picturesAt + PICTURE * number + 2) : ceiling;
                    if (far >= 0) {
                        if (z >= sectors.get(SECTOR * far + 1)) {
                            number = map.get(side);
                            sky = sectors.get(SECTOR * near + 4) < 0 && sectors.get(SECTOR * far + 4) < 0;
                            top = (flags & UPPER_UNPEGGED) != 0 || number < 0 ? ceiling : sectors.get(SECTOR * far + 1) + map.get(picturesAt + PICTURE * number + 2);
                        } else {
                            number = map.get(side + 1);
                            top = (flags & LOWER_UNPEGGED) != 0 ? ceiling : sectors.get(SECTOR * far);
                        }
                    }
                    if (number >= 0) {
                        int picture = picturesAt + PICTURE * number;
                        int width = map.get(picture + 1);
                        int height = map.get(picture + 2);
                        int u = ((int) TornadoMath.floor((fromFront ? s : 1 - s) * length) + map.get(side + 3)) % width;
                        int v = ((int) TornadoMath.floor(top - z) + map.get(side + 4)) % height;
                        u = u < 0 ? u + width : u;
                        v = v < 0 ? v + height : v;
                        colour = texels.get(map.get(picture) + v * width + u);
                        glowing = picture;
                    } else {
                        colour = 0xff303030;
                    }
                }
            }
        } else if (limit >= FAR) {
            sky = true;
        }
        if (sky) {
            int picture = picturesAt + PICTURE * map.get(SKY);
            int width = map.get(picture + 1);
            int height = map.get(picture + 2);
            int u = (int) ((TornadoMath.atan2(dy, dx) * 0.15915494f + 1) * 4 * width) % width;
            int v = TornadoMath.clamp((int) (100 - dz * flat * 160), 0, height - 1);
            colour = texels.get(map.get(picture) + v * width + u);
            best = 4e4f;
            nz = 0;
            glow = 0.8f;
        }
        float red = (colour >> 16 & 255) / 255f;
        float green = (colour >> 8 & 255) / 255f;
        float blue = (colour & 255) / 255f;
        red *= red; // the picture is made for a screen; light adds up differently
        green *= green;
        blue *= blue;
        if (glowing >= 0) {
            float strength = map.get(glowing + 3) / 256f;
            float top = TornadoMath.max(red, TornadoMath.max(green, blue));
            glow = strength * TornadoMath.max(top - 0.12f, 0);
        }
        hit.set(at + T, best);
        hit.set(at + NX, nx);
        hit.set(at + NY, ny);
        hit.set(at + NZ, nz);
        hit.set(at + RED, red);
        hit.set(at + GREEN, green);
        hit.set(at + BLUE, blue);
        hit.set(at + BRIGHT, bright);
        hit.set(at + GLOW, glow);
    }

    /** The last step of MurmurHash3 by Austin Appleby, who gave it to the public domain. */
    static int shuffle(int n) {
        n = (n ^ n >>> 16) * 0x85ebca6b + 0x9e3779b9;
        n = (n ^ n >>> 13) * 0xc2b2ae35;
        return n ^ n >>> 16;
    }

    static float part(int n) {
        return (n >>> 8) / 16777216f;
    }

    /** The light that falls on each dot of the picture: from lamps, from the sector, and once around the corner. */
    static void light(KernelContext context, IntArray map, FloatArray walls, FloatArray sectors, IntArray texels, FloatArray things, IntArray crowd, FloatArray lights,
            FloatArray view, FloatArray hit, FloatArray fallen, int width, int height) {
        int dot = context.globalIdy * width + context.globalIdx;
        int first = 2 * HIT * dot;
        int second = first + HIT;
        float lens = view.get(LENS);
        float across = ((context.globalIdx + 0.5f) / width * 2 - 1) * lens;
        float down = (1 - (context.globalIdy + 0.5f) / height * 2) * lens * height / width * STRETCH + view.get(PITCH); // see STRETCH
        float dx = view.get(COS) + view.get(SIN) * across;
        float dy = view.get(SIN) - view.get(COS) * across;
        float ox = view.get(X);
        float oy = view.get(Y);
        float oz = view.get(Z);
        ray(map, walls, sectors, texels, things, crowd, view, hit, first, ox, oy, oz, dx, dy, down, FAR);
        float t = hit.get(first + T);
        float red = 0;
        float green = 0;
        float blue = 0;
        if (t < 3e4f) {
            float nx = hit.get(first + NX);
            float ny = hit.get(first + NY);
            float nz = hit.get(first + NZ);
            float x = ox + dx * t + nx * 0.1f;
            float y = oy + dy * t + ny * 0.1f;
            float z = oz + down * t + nz * 0.1f;
            float bright = hit.get(first + BRIGHT);
            int seed = shuffle(dot + shuffle((int) view.get(FRAME)));

            // one lamp, chosen by how much it would give, and a ray to see whether something is in the way
            float all = 0;
            int chosen = -1;
            float weight = 0;
            int count = (int) view.get(LIGHT_COUNT);
            for (int i = 0; i < count; i++) {
                float lx = lights.get(LIGHT * i) - x;
                float ly = lights.get(LIGHT * i + 1) - y;
                float lz = lights.get(LIGHT * i + 2) - z;
                float d2 = lx * lx + ly * ly + lz * lz + 64;
                float facing = TornadoMath.max((nx * lx + ny * ly + nz * lz) / TornadoMath.sqrt(d2), 0);
                float gives = facing / d2 * (lights.get(LIGHT * i + 3) + lights.get(LIGHT * i + 4) + lights.get(LIGHT * i + 5));
                all += gives;
                seed = shuffle(seed);
                if (gives > 0 && part(seed) * all < gives) {
                    chosen = i;
                    weight = gives;
                }
            }
            if (chosen >= 0) {
                float radius = lights.get(LIGHT * chosen + 6);
                seed = shuffle(seed);
                float lx = lights.get(LIGHT * chosen) - x + (part(seed) - 0.5f) * radius;
                seed = shuffle(seed);
                float ly = lights.get(LIGHT * chosen + 1) - y + (part(seed) - 0.5f) * radius;
                seed = shuffle(seed);
                float lz = lights.get(LIGHT * chosen + 2) - z + (part(seed) - 0.5f) * radius;
                float distance = TornadoMath.sqrt(lx * lx + ly * ly + lz * lz);
                float reach = 1 - (radius + 2) / distance; // not to the lamp itself, which is a thing as well
                boolean seen = reach <= 0;
                if (!seen) {
                    ray(map, walls, sectors, texels, things, crowd, view, hit, second, x, y, z, lx, ly, lz, reach);
                    seen = hit.get(second + T) >= reach;
                }
                if (seen) {
                    float scale = all / weight;
                    float d2 = distance * distance + 64;
                    float facing = TornadoMath.max((nx * lx + ny * ly + nz * lz) / distance, 0) / d2 * scale;
                    red += facing * lights.get(LIGHT * chosen + 3);
                    green += facing * lights.get(LIGHT * chosen + 4);
                    blue += facing * lights.get(LIGHT * chosen + 5);
                }
            }

            // one ray away from the surface, anywhere: what does it see there?
            seed = shuffle(seed);
            float up = 2 * part(seed) - 1;
            seed = shuffle(seed);
            float angle = 6.2831853f * part(seed);
            float round = TornadoMath.sqrt(TornadoMath.max(1 - up * up, 0));
            float bx = nx + round * TornadoMath.cos(angle);
            float by = ny + round * TornadoMath.sin(angle);
            float bz = nz + up;
            ray(map, walls, sectors, texels, things, crowd, view, hit, second, x, y, z, bx, by, bz, FAR);
            float own = 3 * hit.get(second + GLOW);
            float there = hit.get(second + BRIGHT);
            float back = own + (hit.get(second + T) < 3e4f ? 1.3f * there * there : 0);
            red += back * hit.get(second + RED);
            green += back * hit.get(second + GREEN);
            blue += back * hit.get(second + BLUE);
            float everywhere = 0.45f * bright * bright;
            red += everywhere;
            green += everywhere;
            blue += everywhere;
        }
        fallen.set(4 * dot, red);
        fallen.set(4 * dot + 1, green);
        fallen.set(4 * dot + 2, blue);
        fallen.set(4 * dot + 3, t);
    }
}
