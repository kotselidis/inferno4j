package demo.app;

import java.nio.file.Path;
import java.util.List;

import io.quarkus.runtime.Quarkus;
import io.quarkus.runtime.annotations.QuarkusMain;
import uk.ac.manchester.tornado.api.options.RuntimeFlags;
import uk.ac.manchester.tornado.api.runtime.TornadoRuntimeProvider;

@QuarkusMain
public class Main {

    /** {@code --train} teaches the network again, see {@link Training}. */
    public static void main(String[] args) throws Exception {
        if (List.of(args).contains("--train")) {
            TornadoRuntimeProvider.setProperty(RuntimeFlags.DEVICE_MEMORY, 5L << 30);
            int places = Integer.parseInt(System.getenv().getOrDefault("PLACES", "8"));
            int steps = Integer.parseInt(System.getenv().getOrDefault("STEPS", "6000"));
            Training.run(Data.freedoom(_ -> { }), Path.of("cleaner.safetensors").toAbsolutePath(), places, steps);
            System.exit(0);
        }
        Quarkus.run(args);
    }
}
