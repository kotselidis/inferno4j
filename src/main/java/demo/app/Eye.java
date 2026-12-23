package demo.app;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import uk.ac.manchester.tornado.api.GridScheduler;
import uk.ac.manchester.tornado.api.KernelContext;
import uk.ac.manchester.tornado.api.TaskGraph;
import uk.ac.manchester.tornado.api.TornadoExecutionPlan;
import uk.ac.manchester.tornado.api.WorkerGrid;
import uk.ac.manchester.tornado.api.WorkerGrid1D;
import uk.ac.manchester.tornado.api.WorkerGrid2D;
import uk.ac.manchester.tornado.api.enums.DataTransferMode;
import uk.ac.manchester.tornado.api.exceptions.TornadoExecutionPlanException;
import uk.ac.manchester.tornado.api.tile.TileContext;
import uk.ac.manchester.tornado.api.types.arrays.FloatArray;
import uk.ac.manchester.tornado.api.types.arrays.IntArray;
import uk.ac.manchester.tornado.cufft.CuFft;

/** Turns a {@link World} into pictures: one plan for the GPU, from rays to the numbers of the screen. */
final class Eye implements AutoCloseable {

    static final int WIDTH = 960;
    static final int HEIGHT = 544;
    private static final int DOTS = WIDTH * HEIGHT;

    /** How the Fourier transforms of {@link Glare} run. */
    enum Fourier {
        TILES("cuFFTDx in CUDA Tile kernels"), LIBRARY("cuFFT"), NONE("no glare");

        final String label;

        Fourier(String label) {
            this.label = label;
        }
    }

    final Fourier fourier;
    final FloatArray view = new FloatArray(Trace.VIEW);
    final FloatArray lights = new FloatArray(Trace.LIGHT * Trace.LIGHTS);
    final IntArray picture = new IntArray(DOTS);
    private final FloatArray before = new FloatArray(Trace.VIEW);
    private final TornadoExecutionPlan plan;

    /** The best that works on this computer. */
    static Eye open(Scene scene, Game game) {
        var ways = tools() ? List.of(Fourier.TILES, Fourier.LIBRARY, Fourier.NONE) : List.of(Fourier.LIBRARY, Fourier.NONE);
        for (var way : ways) {
            Eye eye = null;
            try {
                eye = new Eye(scene.world, way);
                scene.show(game, 1, eye, 0, Develop.CLEAN);
                eye.look();
                return eye;
            } catch (RuntimeException | Error e) {
                if (eye != null) {
                    eye.close();
                }
                if (way == ways.getLast()) {
                    throw e;
                }
                org.jboss.logging.Logger.getLogger("Demo").warnf("%s does not work here, trying the next: %s", way.label, e);
            }
        }
        throw new IllegalStateException();
    }

    /** Tile kernels need nvcc of CUDA 13.5 and MathDx, from scripts/install-mathdx.sh; that of jHive will do. */
    static boolean tools() {
        for (String folder : new String[] {".inferno4j", ".jhive"}) {
            var home = Path.of(System.getProperty("user.home"), folder);
            if (Files.exists(home.resolve("toolkit/bin/nvcc")) && Files.exists(home.resolve("mathdx-tile"))) {
                setIfAbsent("tornado.cuda.nvcc", home.resolve("toolkit/bin/nvcc"));
                setIfAbsent("tornado.cuda.mathdx.home", home.resolve("mathdx-tile"));
                return true;
            }
        }
        return false;
    }

    private static void setIfAbsent(String key, Path value) {
        System.getProperties().putIfAbsent(key, value.toString());
    }

    Eye(World world, Fourier fourier) {
        this.fourier = fourier;
        var hit = new FloatArray(2 * Trace.HIT * DOTS);
        var fallen = new FloatArray(4 * DOTS);
        var past = new FloatArray(4 * DOTS);
        var depth = new FloatArray(DOTS);
        var now = new FloatArray(4 * DOTS);
        var a = new FloatArray(4 * DOTS);
        var redGreen = new FloatArray(2 * Glare.SIZE);
        var blue = new FloatArray(2 * Glare.SIZE);
        var spectrum = new FloatArray(2 * Glare.SIZE);
        var bells = FloatArray.fromArray(Glare.bells());
        view.set(Trace.LENS, 1);
        view.set(Trace.COS, 1);
        before.set(Trace.LENS, 1);
        before.set(Trace.COS, 1);
        var context = new KernelContext();
        var grids = new GridScheduler();
        // tag::plan[]
        var graph = new TaskGraph("inferno")
                .transferToDevice(DataTransferMode.FIRST_EXECUTION, world.walls, world.texels, hit, fallen, past, depth, now, a, redGreen, blue, spectrum, bells)
                .transferToDevice(DataTransferMode.EVERY_EXECUTION, world.map, world.sectors, world.things, world.crowd, lights, view, before)
                .task("light", Trace::light, context, world.map, world.walls, world.sectors, world.texels, world.things, world.crowd, lights, view, hit, fallen, WIDTH, HEIGHT)
                .task("steady", Develop::steady, context, view, before, hit, fallen, past, depth, now, WIDTH, HEIGHT)
                .task("remember", Develop::remember, context, hit, now, past, depth)
                .task("smooth1", Develop::smooth, context, hit, now, a, 1, WIDTH, HEIGHT)
                .task("smooth2", Develop::smooth, context, hit, a, now, 2, WIDTH, HEIGHT)
                .task("smooth3", Develop::smooth, context, hit, now, a, 4, WIDTH, HEIGHT)
                .task("smooth4", Develop::smooth, context, hit, a, now, 8, WIDTH, HEIGHT)
                .task("colour", Develop::colour, context, view, hit, now, fallen, a)
                .task("load", Glare::load, context, a, redGreen, blue, WIDTH, HEIGHT);
        // end::plan[]
        for (String task : new String[] {"light", "steady", "smooth1", "smooth2", "smooth3", "smooth4", "print"}) {
            var grid = new WorkerGrid2D(WIDTH, HEIGHT);
            grid.setLocalWork(8, 8, 1);
            grids.addWorkerGrid("inferno." + task, grid);
        }
        grids.addWorkerGrid("inferno.remember", new WorkerGrid1D(DOTS));
        grids.addWorkerGrid("inferno.colour", new WorkerGrid1D(DOTS));
        grids.addWorkerGrid("inferno.load", new WorkerGrid2D(Glare.COLUMNS, Glare.ROWS));
        int number = 0;
        for (var mesh : new FloatArray[] {redGreen, blue}) {
            number++;
            if (fourier == Fourier.TILES) {
                var tiles = new TileContext();
                graph.task("rowsForward" + number, Glare::rowsForward, tiles, mesh, spectrum)
                        .task("columns" + number, Glare::columns, tiles, spectrum, bells)
                        .task("rowsInverse" + number, Glare::rowsInverse, tiles, spectrum, mesh);
                grids.addWorkerGrid("inferno.rowsForward" + number, blocks(Glare.ROW_BLOCKS));
                grids.addWorkerGrid("inferno.columns" + number, blocks(Glare.COLUMN_BLOCKS));
                grids.addWorkerGrid("inferno.rowsInverse" + number, blocks(Glare.ROW_BLOCKS));
            } else if (fourier == Fourier.LIBRARY) {
                graph.libraryTask("forward" + number, CuFft::cufftForward2dC2C, mesh, spectrum, Glare.ROWS, Glare.COLUMNS)
                        .task("multiply" + number, Glare::multiply, context, spectrum, bells)
                        .libraryTask("inverse" + number, CuFft::cufftInverse2dC2C, spectrum, mesh, Glare.ROWS, Glare.COLUMNS);
                grids.addWorkerGrid("inferno.multiply" + number, new WorkerGrid1D(Glare.SIZE));
            }
        }
        graph.task("print", Develop::print, context, view, a, redGreen, blue, picture, WIDTH, HEIGHT)
                .transferToHost(DataTransferMode.EVERY_EXECUTION, picture);
        plan = new TornadoExecutionPlan(graph.snapshot()).withGridScheduler(grids);
    }

    private static WorkerGrid blocks(int count) {
        var grid = new WorkerGrid1D(count);
        grid.setLocalWork(1, 1, 1);
        return grid;
    }

    void look() {
        plan.execute();
        for (int i = 0; i < Trace.VIEW; i++) {
            before.set(i, view.get(i));
        }
    }

    String device() {
        return plan.getDevice(0).getPhysicalDevice().getDeviceName();
    }

    @Override
    public void close() {
        try {
            plan.close();
        } catch (TornadoExecutionPlanException e) {
            throw new IllegalStateException("could not release the GPU", e);
        }
    }
}
