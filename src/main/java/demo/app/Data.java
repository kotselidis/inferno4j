package demo.app;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.function.IntConsumer;
import java.util.zip.ZipInputStream;

/** The levels, pictures and sounds of Freedoom, which are free. They are fetched once. */
final class Data {

    private static final String FROM = "https://github.com/freedoom/freedoom/releases/download/v0.13.0/freedoom-0.13.0.zip";
    private static final String SHA = "3f9b264f3e3ce503b4fb7f6bdcb1f419d93c7b546f4df3e874dd878db9688f59";
    private static final int BYTES = 24_143_781;

    private Data() {
    }

    /** @param percent hears how much has arrived */
    static Path freedoom(IntConsumer percent) throws IOException, InterruptedException {
        var folder = Path.of(System.getProperty("user.home"), ".cache", "inferno4j");
        var wad = folder.resolve("freedoom1.wad");
        if (Files.exists(wad)) {
            return wad;
        }
        Files.createDirectories(folder);
        var zip = Files.createTempFile(folder, "freedoom", ".zip");
        var part = Files.createTempFile(folder, "freedoom", ".wad");
        try (var client = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).build()) {
            var answer = client.send(HttpRequest.newBuilder(URI.create(FROM)).build(), HttpResponse.BodyHandlers.ofInputStream());
            if (answer.statusCode() != 200) {
                throw new IOException("Freedoom could not be fetched: HTTP " + answer.statusCode());
            }
            var sha = MessageDigest.getInstance("SHA-256");
            try (var in = answer.body(); var out = Files.newOutputStream(zip)) {
                var bytes = new byte[1 << 16];
                long sum = 0;
                for (int n = in.read(bytes); n >= 0; n = in.read(bytes)) {
                    out.write(bytes, 0, n);
                    sha.update(bytes, 0, n);
                    sum += n;
                    percent.accept((int) (100 * sum / BYTES));
                }
            }
            if (!HexFormat.of().formatHex(sha.digest()).equals(SHA)) {
                throw new IOException("The file from " + FROM + " is not the one that was expected");
            }
            try (var in = new ZipInputStream(Files.newInputStream(zip))) {
                for (var entry = in.getNextEntry(); entry != null; entry = in.getNextEntry()) {
                    if (entry.getName().endsWith("/freedoom1.wad")) {
                        Files.copy(in, part, StandardCopyOption.REPLACE_EXISTING);
                        Files.move(part, wad, StandardCopyOption.ATOMIC_MOVE); // another start never sees half of it
                        return wad;
                    }
                }
            }
            throw new IOException("There is no freedoom1.wad in " + FROM);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        } finally {
            Files.deleteIfExists(zip);
            Files.deleteIfExists(part);
        }
    }
}
