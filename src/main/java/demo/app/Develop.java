package demo.app;

import uk.ac.manchester.tornado.api.KernelContext;
import uk.ac.manchester.tornado.api.math.TornadoMath;
import uk.ac.manchester.tornado.api.types.arrays.FloatArray;
import uk.ac.manchester.tornado.api.types.arrays.IntArray;

/** From a few rays for each dot, which give a grainy picture, to one that can be shown. */
final class Develop {

    static final int EXPOSURE = 11; // in the view, after those of Trace
    static final int SUDDEN = 12; // how much of the past to forget, because a light went on or off
    static final int HURT = 13;
    static final int GLAD = 14;
    static final int SUIT = 15;
    static final int LOOK = 16; // one of these:
    static final int CLEAN = 0;
    static final int GRAINY = 1; // the rays of this frame only
    static final int NETWORK = 3; // cleaned by the network
    static final int CLASSIC = 2; // no rays for light, but that of the sector, darker far away

    private Develop() {
    }

    // tag::steady[]
    /** Finds each dot in the frame before, and adds the new light to what was known there. */
    static void steady(KernelContext context, FloatArray view, FloatArray before, FloatArray hit, FloatArray fallen, FloatArray past, FloatArray depth, FloatArray now, int width, int height) {
        int dot = context.globalIdy * width + context.globalIdx;
        int first = 2 * Trace.HIT * dot;
        float t = hit.get(first + Trace.T);
        float lens = view.get(Trace.LENS);
        float across = ((context.globalIdx + 0.5f) / width * 2 - 1) * lens;
        float down = (1 - (context.globalIdy + 0.5f) / height * 2) * lens * height / width * Trace.STRETCH + view.get(Trace.PITCH);
        float x = view.get(Trace.X) + (view.get(Trace.COS) + view.get(Trace.SIN) * across) * t - before.get(Trace.X);
        float y = view.get(Trace.Y) + (view.get(Trace.SIN) - view.get(Trace.COS) * across) * t - before.get(Trace.Y);
        float z = view.get(Trace.Z) + down * t - before.get(Trace.Z);
        float ahead = x * before.get(Trace.COS) + y * before.get(Trace.SIN);
        float aside = x * before.get(Trace.SIN) - y * before.get(Trace.COS);
        float column = (aside / ahead / before.get(Trace.LENS) + 1) * 0.5f * width - 0.5f;
        float row = (1 - (z / ahead - before.get(Trace.PITCH)) / (before.get(Trace.LENS) * height / width * Trace.STRETCH)) * 0.5f * height - 0.5f;
        float r = 0;
        float g = 0;
        float b = 0;
        float count = 0;
        float sum = 0;
        int left = (int) TornadoMath.floor(column);
        int top = (int) TornadoMath.floor(row);
        if (ahead > 0 && t < 3e4f) {
            for (int i = 0; i < 4; i++) {
                int px = left + (i & 1);
                int py = top + (i >> 1);
                if (px >= 0 && py >= 0 && px < width && py < height) {
                    int old = py * width + px;
                    float weight = ((i & 1) == 0 ? 1 - (column - left) : column - left) * ((i >> 1) == 0 ? 1 - (row - top) : row - top);
                    if (TornadoMath.abs(depth.get(old) - ahead) < 0.03f * ahead + 1) { // the same surface?
                        r += weight * past.get(4 * old);
                        g += weight * past.get(4 * old + 1);
                        b += weight * past.get(4 * old + 2);
                        count += weight * past.get(4 * old + 3);
                        sum += weight;
                    }
                }
            }
        }
        float known = sum > 0.05f ? TornadoMath.min(count / sum, view.get(SUDDEN)) : 0;
        float fresh = 1 / (known + 1);
        float old = sum > 0.05f ? (1 - fresh) / sum : 0;
        now.set(4 * dot, r * old + fallen.get(4 * dot) * fresh);
        now.set(4 * dot + 1, g * old + fallen.get(4 * dot + 1) * fresh);
        now.set(4 * dot + 2, b * old + fallen.get(4 * dot + 2) * fresh);
        now.set(4 * dot + 3, known + 1);
    }
    // end::steady[]

    /** Keeps this frame for the next. */
    static void remember(KernelContext context, FloatArray hit, FloatArray now, FloatArray past, FloatArray depth) {
        int dot = context.globalIdx;
        for (int i = 0; i < 4; i++) {
            past.set(4 * dot + i, now.get(4 * dot + i));
        }
        depth.set(dot, hit.get(2 * Trace.HIT * dot + Trace.T));
    }

    /** Averages with dots {@code step} away, but only on the same surface: a corner stays sharp. */
    static void smooth(KernelContext context, FloatArray hit, FloatArray from, FloatArray to, int step, int width, int height) {
        int x = context.globalIdx;
        int y = context.globalIdy;
        int dot = y * width + x;
        int first = 2 * Trace.HIT * dot;
        float t = hit.get(first + Trace.T);
        float nx = hit.get(first + Trace.NX);
        float ny = hit.get(first + Trace.NY);
        float nz = hit.get(first + Trace.NZ);
        float r = 0;
        float g = 0;
        float b = 0;
        float sum = 0;
        float seen = from.get(4 * dot + 3);
        float mine = from.get(4 * dot) + from.get(4 * dot + 1) + from.get(4 * dot + 2);
        float strict = TornadoMath.min(seen, 16) * 0.35f / (mine + 0.05f); // the longer it was watched, the less it is mixed
        for (int j = -2; j <= 2; j++) {
            for (int i = -2; i <= 2; i++) {
                int px = x + i * step;
                int py = y + j * step;
                if (px >= 0 && py >= 0 && px < width && py < height) {
                    int other = py * width + px;
                    int its = 2 * Trace.HIT * other;
                    float alike = nx * hit.get(its + Trace.NX) + ny * hit.get(its + Trace.NY) + nz * hit.get(its + Trace.NZ);
                    float far = TornadoMath.abs(hit.get(its + Trace.T) - t) / (t * 0.02f * step + 1);
                    float theirs = from.get(4 * other) + from.get(4 * other + 1) + from.get(4 * other + 2);
                    float weight = (i == 0 && j == 0 ? 1 : alike > 0.9f ? 1 : 0) * TornadoMath.exp(-(i * i + j * j) * 0.3f - far - strict * TornadoMath.abs(theirs - mine));
                    r += weight * from.get(4 * other);
                    g += weight * from.get(4 * other + 1);
                    b += weight * from.get(4 * other + 2);
                    sum += weight;
                }
            }
        }
        to.set(4 * dot, r / sum);
        to.set(4 * dot + 1, g / sum);
        to.set(4 * dot + 2, b / sum);
        to.set(4 * dot + 3, seen);
    }

    static final int CELL = 4; // dots, for the network
    static final int LEVELS = 5; // pictures: as it is, and after each round of smoothing
    static final int FEATURES = 14; // numbers that the network gets of each cell

    /** What the network looks at, for each cell of 4 x 4 dots: how bright each level is, how they differ, and where edges are. */
    static void summary(KernelContext context, FloatArray hit, FloatArray l0, FloatArray l1, FloatArray l2, FloatArray l3, FloatArray l4, FloatArray features, int width, int height) {
        int columns = width / CELL;
        int cells = columns * (height / CELL);
        int cell = context.globalIdy * columns + context.globalIdx;
        int middle = 2 * Trace.HIT * ((context.globalIdy * CELL + 2) * width + context.globalIdx * CELL + 2);
        float t = hit.get(middle + Trace.T);
        float b0 = 0;
        float b1 = 0;
        float b2 = 0;
        float b3 = 0;
        float b4 = 0;
        float d0 = 0;
        float d1 = 0;
        float d2 = 0;
        float d3 = 0;
        float squares = 0;
        float seen = 0;
        float edges = 0;
        float steps = 0;
        for (int j = 0; j < CELL; j++) {
            for (int i = 0; i < CELL; i++) {
                int dot = (context.globalIdy * CELL + j) * width + context.globalIdx * CELL + i;
                float v0 = level(l0, dot);
                float v1 = level(l1, dot);
                float v2 = level(l2, dot);
                float v3 = level(l3, dot);
                float v4 = level(l4, dot);
                b0 += v0;
                b1 += v1;
                b2 += v2;
                b3 += v3;
                b4 += v4;
                squares += v0 * v0;
                d0 += TornadoMath.abs(v0 - v1);
                d1 += TornadoMath.abs(v1 - v2);
                d2 += TornadoMath.abs(v2 - v3);
                d3 += TornadoMath.abs(v3 - v4);
                seen += l0.get(4 * dot + 3);
                int its = 2 * Trace.HIT * dot;
                float alike = hit.get(its + Trace.NX) * hit.get(middle + Trace.NX) + hit.get(its + Trace.NY) * hit.get(middle + Trace.NY) + hit.get(its + Trace.NZ) * hit.get(middle + Trace.NZ);
                edges += 1 - alike;
                steps += TornadoMath.min(TornadoMath.abs(hit.get(its + Trace.T) - t) / (0.05f * t + 1), 1);
            }
        }
        float part = 1f / (CELL * CELL);
        features.set(cell, b0 * part);
        features.set(cells + cell, b1 * part);
        features.set(2 * cells + cell, b2 * part);
        features.set(3 * cells + cell, b3 * part);
        features.set(4 * cells + cell, b4 * part);
        features.set(5 * cells + cell, 4 * d0 * part);
        features.set(6 * cells + cell, 4 * d1 * part);
        features.set(7 * cells + cell, 4 * d2 * part);
        features.set(8 * cells + cell, 4 * d3 * part);
        features.set(9 * cells + cell, 4 * TornadoMath.sqrt(TornadoMath.max(squares * part - b0 * part * b0 * part, 0)));
        features.set(10 * cells + cell, 1 / TornadoMath.sqrt(TornadoMath.max(seen * part, 1)));
        features.set(11 * cells + cell, edges * part);
        features.set(12 * cells + cell, steps * part);
        features.set(13 * cells + cell, TornadoMath.min(t / 2000, 2));
    }

    private static float level(FloatArray light, int dot) {
        float sum = light.get(4 * dot) + light.get(4 * dot + 1) + light.get(4 * dot + 2);
        return sum / (sum + 1);
    }

    // tag::mix[]
    /** Mixes the levels as the network says. It has said so for every second dot; between them the shares go over into each other. */
    static void mix(KernelContext context, FloatArray l0, FloatArray l1, FloatArray l2, FloatArray l3, FloatArray l4, FloatArray shares, FloatArray to, int width, int height) {
        int columns = width / 2;
        int rows = height / 2;
        float x = TornadoMath.clamp((context.globalIdx + 0.5f) / 2 - 0.5f, 0, columns - 1.001f);
        float y = TornadoMath.clamp((context.globalIdy + 0.5f) / 2 - 0.5f, 0, rows - 1.001f);
        int left = (int) x;
        int at = (int) y * columns + left;
        float right = x - left;
        float below = y - (int) y;
        int size = columns * rows;
        float s0 = share(shares, at, columns, right, below);
        float s1 = share(shares, size + at, columns, right, below);
        float s2 = share(shares, 2 * size + at, columns, right, below);
        float s3 = share(shares, 3 * size + at, columns, right, below);
        float s4 = share(shares, 4 * size + at, columns, right, below);
        float brighter = share(shares, 5 * size + at, columns, right, below);
        int dot = 4 * (context.globalIdy * width + context.globalIdx);
        for (int i = 0; i < 3; i++) {
            to.set(dot + i, brighter * (s0 * l0.get(dot + i) + s1 * l1.get(dot + i) + s2 * l2.get(dot + i) + s3 * l3.get(dot + i) + s4 * l4.get(dot + i)));
        }
    }
    // end::mix[]

    private static float share(FloatArray shares, int at, int columns, float right, float below) {
        return (1 - below) * ((1 - right) * shares.get(at) + right * shares.get(at + 1)) + below * ((1 - right) * shares.get(at + columns) + right * shares.get(at + columns + 1));
    }

    /** Light on a surface of some colour, and what glows by itself. */
    static void colour(KernelContext context, FloatArray view, FloatArray hit, FloatArray light, FloatArray grainy, FloatArray hdr) {
        int dot = context.globalIdx;
        int first = 2 * Trace.HIT * dot;
        boolean sky = hit.get(first + Trace.T) > 3e4f;
        float glow = hit.get(first + Trace.GLOW) * (sky ? 1 : 2.2f);
        float r = light.get(4 * dot) + glow;
        float g = light.get(4 * dot + 1) + glow;
        float b = light.get(4 * dot + 2) + glow;
        float look = view.get(LOOK);
        if (look == GRAINY) {
            r = grainy.get(4 * dot) + glow;
            g = grainy.get(4 * dot + 1) + glow;
            b = grainy.get(4 * dot + 2) + glow;
        } else if (look == CLASSIC) {
            float bright = hit.get(first + Trace.BRIGHT);
            r = sky ? glow : 0.6f * bright * bright * TornadoMath.clamp(1.25f - hit.get(first + Trace.T) / 1600, 0.15f, 1);
            g = r;
            b = r;
        }
        hdr.set(4 * dot, hit.get(first + Trace.RED) * r);
        hdr.set(4 * dot + 1, hit.get(first + Trace.GREEN) * g);
        hdr.set(4 * dot + 2, hit.get(first + Trace.BLUE) * b);
    }

    /** From light to the numbers of a screen. */
    static void print(KernelContext context, FloatArray view, FloatArray hdr, FloatArray redGreen, FloatArray blue, IntArray picture, int width, int height) {
        int x = context.globalIdx;
        int y = context.globalIdy;
        int dot = y * width + x;
        float mx = TornadoMath.max((x + 0.5f) / Glare.COARSE - 0.5f, 0);
        float my = TornadoMath.max((y + 0.5f) / Glare.COARSE - 0.5f, 0);
        int ix = (int) mx;
        int iy = (int) my;
        float gr = 0;
        float gg = 0;
        float gb = 0;
        for (int i = 0; i < 4; i++) {
            float weight = ((i & 1) == 0 ? 1 - (mx - ix) : mx - ix) * ((i >> 1) == 0 ? 1 - (my - iy) : my - iy);
            int at = 2 * ((iy + (i >> 1)) * Glare.COLUMNS + ix + (i & 1));
            gr += weight * redGreen.get(at);
            gg += weight * redGreen.get(at + 1);
            gb += weight * blue.get(at);
        }
        float exposure = view.get(EXPOSURE);
        float glare = view.get(LOOK) == CLASSIC ? 0 : 0.16f;
        float hurt = view.get(HURT);
        float glad = view.get(GLAD);
        float suit = view.get(SUIT);
        float r = exposure * (hdr.get(4 * dot) + glare * gr) * (1 - 0.5f * suit) + 0.35f * hurt + 0.08f * glad;
        float g = exposure * (hdr.get(4 * dot + 1) + glare * gg) * (1 - 0.8f * hurt) + 0.06f * glad + 0.02f * suit;
        float b = exposure * (hdr.get(4 * dot + 2) + glare * gb) * (1 - 0.8f * hurt) * (1 - 0.6f * suit);
        picture.set(dot, 0xff000000 | screen(b) << 16 | screen(g) << 8 | screen(r));
    }

    /** Bright light turns pale instead of being cut off: x / (1 + x), but so that 5 becomes white, and a little darker in the shadows. */
    private static int screen(float light) {
        float v = TornadoMath.clamp(light * (1 + light / 25) / (1 + light), 0, 1);
        v = v * (0.6f + 0.4f * TornadoMath.sqrt(v)) * 1.05f;
        return (int) (255 * TornadoMath.sqrt(TornadoMath.min(v, 1)) + 0.5f);
    }
}
