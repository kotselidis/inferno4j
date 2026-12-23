package demo.app;

import java.io.IOException;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

import ai.beestream.jitnn.F;
import ai.beestream.jitnn.Grad;
import ai.beestream.jitnn.Tensor;
import ai.beestream.jitnn.io.StateDict;
import ai.beestream.jitnn.nn.Conv2d;
import ai.beestream.jitnn.nn.Module;
import uk.ac.manchester.tornado.api.types.arrays.FloatArray;

/**
 * A small neural network, in jitNN, that says how much to clean. The smoothing in {@link Develop} leaves five pictures, from grainy to
 * smooth. Where light is still grainy the smooth one is best, where a shadow has an edge another one is. It was trained on this game,
 * see {@link Training}. Belongs to one thread, as jitNN wants it.
 */
final class Cleaner extends Module {

    static final int COLUMNS = Eye.WIDTH / Develop.CELL;
    static final int ROWS = Eye.HEIGHT / Develop.CELL;

    // tag::network[]
    private final Conv2d in = child(new Conv2d(Develop.FEATURES, 48, 3, 1, 1, 1));
    private final Conv2d fine = child(new Conv2d(48, 48, 3, 1, 1, 2));
    private final Conv2d down = child(new Conv2d(48, 64, 3, 2, 1, 3));
    private final Conv2d wide1 = child(new Conv2d(64, 64, 3, 1, 1, 4));
    private final Conv2d wide2 = child(new Conv2d(64, 64, 3, 1, 1, 5));
    private final Conv2d join = child(new Conv2d(64 + 48, 48, 3, 1, 1, 6));
    private final Conv2d out = child(new Conv2d(48, 4 * (Develop.LEVELS + 1), 3, 1, 1, 7));

    /**
     * @param features pictures x 14 x rows x columns, one for each cell of 4 x 4 dots
     * @return pictures x 6 x 2 rows x 2 columns: how much of each level, together 1, and then by how much to make all of it brighter
     */
    @Override
    public Tensor forward(Tensor features) {
        Tensor x = in.forward(features).silu();
        x = x.add(fine.forward(x).silu());
        Tensor y = down.forward(x).silu();
        y = y.add(wide1.forward(y).silu());
        y = y.add(wide2.forward(y).silu());
        y = F.interpolate(y, x.dim(2), x.dim(3), false, false);
        y = join.forward(Tensor.cat(1, y, x)).silu();
        Tensor said = F.depthToSpace(out.forward(y), 2, "DCR");
        Tensor shares = said.narrow(1, 0, Develop.LEVELS).clamp(-12, 12).exp();
        Tensor brighter = said.narrow(1, Develop.LEVELS, 1).clamp(-1, 1).exp();
        return Tensor.cat(1, shares.div(shares.sum(1, true)), brighter);
    }
    // end::network[]

    private float[] said = new float[0];

    /** One picture. */
    void look(FloatArray features, FloatArray shares) {
        if (said.length == 0) {
            said = new float[shares.getSize()];
        }
        said = Grad.inference(() -> forward(Tensor.of(features, 1, Develop.FEATURES, ROWS, COLUMNS))).toFloatArray(said);
        MemorySegment.copy(said, 0, shares.getSegment(), ValueLayout.JAVA_FLOAT, 0, said.length);
    }

    /** Compiles it, so that the first picture does not wait. */
    void warmUp() {
        look(new FloatArray(Develop.FEATURES * ROWS * COLUMNS), new FloatArray((Develop.LEVELS + 1) * 4 * ROWS * COLUMNS));
    }

    /** With what it has learned. */
    static Cleaner trained() throws IOException {
        Path file = Files.createTempFile("cleaner", ".safetensors");
        try (var in = Cleaner.class.getResourceAsStream("/cleaner.safetensors")) {
            Files.copy(in, file, StandardCopyOption.REPLACE_EXISTING);
            return load(file);
        } finally {
            Files.delete(file);
        }
    }

    static Cleaner load(Path file) throws IOException {
        var cleaner = new Cleaner();
        cleaner.train(false);
        var state = StateDict.load(file);
        var parameters = cleaner.parameters();
        for (int i = 0; i < parameters.size(); i++) {
            parameters.get(i).copyFrom(state.tensor("weights." + i).toFloatArray());
        }
        return cleaner;
    }

    void save(Path file) throws IOException {
        var values = parameters().stream().map(Tensor::toFloatArray).toList();
        var state = new StateDict();
        for (int i = 0; i < values.size(); i++) {
            state.put("weights." + i, Tensor.of(values.get(i), parameters().get(i).shape().dims()));
        }
        state.save(file);
    }
}
