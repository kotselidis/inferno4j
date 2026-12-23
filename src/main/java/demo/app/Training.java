package demo.app;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.Set;

import ai.beestream.jitnn.F;
import ai.beestream.jitnn.Grad;
import ai.beestream.jitnn.JitnnRuntime;
import ai.beestream.jitnn.Tensor;
import ai.beestream.jitnn.nn.optim.Adam;
import ai.beestream.jitnn.nn.optim.LRScheduler;

/**
 * Teaches the {@link Cleaner}, on the GPU. Not needed to run the demo. The player is put somewhere in a level and time stands still. After
 * 400 frames the light is as good as true; then a few frames in motion give what the game would have at that moment.
 */
final class Training {

    /** Not used for learning, only to see how well it does where it has never been. */
    private static final Set<String> UNSEEN = Set.of("E1M2", "E2M2", "E3M3", "E4M1");
    private static final int SIDE = 128; // dots of a sample
    private static final int CELLS = SIDE / Develop.CELL;
    private static final int TRUE = 400; // frames
    private static final int BATCH = 12;

    /** @param levels as half floats, because there are many */
    private record Sample(float[] features, short[] levels, short[] truth, int frames) {
    }

    private Training() {
    }

    static void run(Path wadFile, Path result, int places, int steps) throws Exception {
        var wad = new Wad(wadFile);
        var learn = new ArrayList<Sample>();
        var test = new ArrayList<Sample>();
        long start = System.nanoTime();
        for (String name : wad.names("E").stream().filter(n -> n.matches("E[1-4]M[1-9]")).distinct().sorted().toList()) {
            gather(wad, name, places, UNSEEN.contains(name) ? test : learn);
        }
        System.out.printf("%d samples to learn, %d to test, after %d s%n", learn.size(), test.size(), (System.nanoTime() - start) / 1_000_000_000);
        var cleaner = new Cleaner();
        System.out.printf("%,d weights%n", cleaner.parameterCount());
        var optimizer = Adam.adamW(cleaner.parameters(), 1e-3f, 1e-4f);
        var rate = LRScheduler.warmupCosine(optimizer, 100, steps, 0.02f);
        var random = new Random(1);
        double sum = 0;
        for (int step = 1; step <= steps; step++) {
            var batch = new ArrayList<Sample>();
            for (int i = 0; i < BATCH; i++) {
                batch.add(learn.get(random.nextInt(learn.size())));
            }
            // tag::training[]
            Tensor mixed = mix(cleaner.forward(features(batch)), levels(batch));
            Tensor loss = seen(mixed).sub(seen(truth(batch))).abs().mean();
            loss.backward();
            optimizer.clipGradNorm(1f);
            optimizer.step();
            JitnnRuntime.sync(loss); // now it all runs, as one GPU plan
            // end::training[]
            sum += loss.item();
            optimizer.zeroGrad();
            rate.step();
            if (step % 500 == 0 || step == 50) {
                System.out.printf("step %d: loss %.5f, %d s%n", step, sum / (step == 50 ? 50 : step == 500 ? 450 : 500), (System.nanoTime() - start) / 1_000_000_000);
                sum = 0;
            }
        }
        cleaner.save(result);
        report(cleaner, test);
    }

    /** How far each way of cleaning is from the truth, in levels it has not seen, in 1/255. */
    private static void report(Cleaner cleaner, List<Sample> test) {
        for (int[] range : new int[][] {{1, 3}, {4, 11}, {12, 99}}) {
            var some = test.stream().filter(s -> s.frames >= range[0] && s.frames <= range[1]).toList();
            var wrong = new double[Develop.LEVELS + 1];
            int batches = some.size() / BATCH;
            for (int b = 0; b < batches; b++) {
                var batch = some.subList(b * BATCH, (b + 1) * BATCH);
                for (int level = 0; level <= Develop.LEVELS; level++) {
                    int only = level;
                    wrong[level] += Grad.inference(() -> {
                        Tensor light = only == Develop.LEVELS ? mix(cleaner.forward(features(batch)), levels(batch)) : levels(batch).narrow(1, only, 1).reshape(BATCH, 3, SIDE, SIDE);
                        return seen(light).sub(seen(truth(batch))).abs().mean();
                    }).item() * 255 / batches;
                }
            }
            System.out.printf("%d to %d frames known, %d samples: grainy %.2f, smoothed once %.2f, twice %.2f, 3 times %.2f, 4 times %.2f, network %.2f%n", range[0], range[1], some.size(), wrong[0],
                    wrong[1], wrong[2], wrong[3], wrong[4], wrong[5]);
        }
    }

    private static Tensor mix(Tensor shares, Tensor levels) {
        Tensor all = F.interpolate(shares, SIDE, SIDE, true, false);
        Tensor light = all.narrow(1, 0, Develop.LEVELS).unsqueeze(2).mul(levels).sum(1, false);
        return light.mul(all.narrow(1, Develop.LEVELS, 1));
    }

    /** About what a screen shows of it. */
    private static Tensor seen(Tensor light) {
        return light.div(light.add(1));
    }

    private static Tensor features(List<Sample> batch) {
        int size = Develop.FEATURES * CELLS * CELLS;
        var all = new float[batch.size() * size];
        for (int i = 0; i < batch.size(); i++) {
            System.arraycopy(batch.get(i).features, 0, all, i * size, size);
        }
        return Tensor.of(all, batch.size(), Develop.FEATURES, CELLS, CELLS);
    }

    private static Tensor levels(List<Sample> batch) {
        return Tensor.of(floats(batch.stream().map(Sample::levels).toList()), batch.size(), Develop.LEVELS, 3, SIDE, SIDE);
    }

    private static Tensor truth(List<Sample> batch) {
        return Tensor.of(floats(batch.stream().map(Sample::truth).toList()), batch.size(), 3, SIDE, SIDE);
    }

    private static float[] floats(List<short[]> parts) {
        int size = parts.getFirst().length;
        var all = new float[parts.size() * size];
        for (int p = 0; p < parts.size(); p++) {
            for (int i = 0; i < size; i++) {
                all[p * size + i] = Float.float16ToFloat(parts.get(p)[i]);
            }
        }
        return all;
    }

    private static void gather(Wad wad, String name, int places, List<Sample> into) {
        var random = new Random(name.hashCode());
        var level = new Level(wad, name);
        var game = new Game(level, 2);
        var scene = new Scene(wad, level, game);
        try (var eye = new Eye(scene.world, Eye.Fourier.NONE)) {
            int frame = 0;
            for (int place = 0; place < places;) {
                var thing = level.things.get(random.nextInt(level.things.size()));
                if (level.at(thing.x(), thing.y()) == null) {
                    continue;
                }
                place++;
                var pilot = new Pilot(game);
                game.player.place(thing.x(), thing.y());
                game.player.angle = random.nextFloat() * 6.28f;
                for (int i = random.nextInt(70); i > 0; i--) { // something may happen there
                    game.player.health = 100;
                    game.tic(pilot.input());
                    game.hear();
                }
                float x = game.player.x;
                float y = game.player.y;
                float angle = game.player.angle;
                game.pitch = random.nextInt(3) == 0 ? (random.nextFloat() - 0.5f) * 0.6f : 0;
                for (int i = 0; i < TRUE; i++) {
                    scene.show(game, 1, eye, frame++, Develop.CLEAN);
                    eye.view.set(Develop.SUDDEN, i == 0 ? 0 : TRUE);
                    eye.keep = i == TRUE - 1;
                    eye.look(null);
                }
                float[] truth = eye.levels[0].toHeapArray();
                for (int time = 0; time < 3; time++) {
                    int frames = new int[] {1 + random.nextInt(3), 4 + random.nextInt(8), 12 + random.nextInt(14)}[time];
                    float dx = (random.nextFloat() - 0.5f) * 14;
                    float dy = (random.nextFloat() - 0.5f) * 14;
                    float turn = random.nextInt(3) == 0 ? 0 : (random.nextFloat() - 0.5f) * 0.12f;
                    for (int i = frames - 1; i >= 0; i--) {
                        if (level.at(x - i * dx, y - i * dy) != null) {
                            game.player.place(x - i * dx, y - i * dy);
                        }
                        game.player.angle = angle - i * turn;
                        scene.show(game, 1, eye, frame++, Develop.CLEAN);
                        eye.view.set(Develop.SUDDEN, i == frames - 1 ? 0 : 24);
                        eye.keep = i == 0;
                        eye.look(null);
                    }
                    cut(eye, truth, frames, random, into);
                }
            }
        }
        System.out.println(name + ": " + into.size());
    }

    private static void cut(Eye eye, float[] truth, int frames, Random random, List<Sample> into) {
        float[] features = eye.features.toHeapArray();
        var pictures = new float[Develop.LEVELS + 1][];
        for (int i = 0; i < Develop.LEVELS; i++) {
            pictures[i] = eye.levels[i].toHeapArray();
        }
        pictures[Develop.LEVELS] = truth;
        for (int n = 0; n < 3; n++) {
            int left = random.nextInt(Cleaner.COLUMNS - CELLS + 1);
            int top = random.nextInt(Cleaner.ROWS - CELLS + 1);
            var own = new float[Develop.FEATURES * CELLS * CELLS];
            for (int f = 0; f < Develop.FEATURES; f++) {
                for (int y = 0; y < CELLS; y++) {
                    System.arraycopy(features, (f * Cleaner.ROWS + top + y) * Cleaner.COLUMNS + left, own, (f * CELLS + y) * CELLS, CELLS);
                }
            }
            var parts = new short[Develop.LEVELS + 1][3 * SIDE * SIDE];
            for (int p = 0; p < parts.length; p++) {
                for (int c = 0; c < 3; c++) {
                    for (int y = 0; y < SIDE; y++) {
                        for (int x = 0; x < SIDE; x++) {
                            parts[p][(c * SIDE + y) * SIDE + x] = Float.floatToFloat16(pictures[p][4 * ((top * Develop.CELL + y) * Eye.WIDTH + left * Develop.CELL + x) + c]);
                        }
                    }
                }
            }
            var levels = new short[Develop.LEVELS * parts[0].length];
            for (int p = 0; p < Develop.LEVELS; p++) {
                System.arraycopy(parts[p], 0, levels, p * parts[p].length, parts[p].length);
            }
            into.add(new Sample(own, levels, parts[Develop.LEVELS], frames));
        }
    }
}
