package at.itarchitects.fxiconcreator.ai;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.function.DoubleConsumer;
import java.util.function.LongConsumer;

/** Keeps models in one folder. A file only gets its final name after its hash has been checked. */
final class ModelStore {

    static final class HashMismatchException extends IOException {

        private static final long serialVersionUID = 1L;

        HashMismatchException(String file) {
            super("The download of " + file + " is damaged");
        }
    }

    private static final int BUFFER = 1 << 20;
    /** The language models of versions up to 1.2.1, which nothing uses any more. */
    private static final List<String> FORMER_MODELS = List.of(
            "Qwen3.5-4B-Q4_0.gguf", "Qwen3-1.7B-Q4_0.gguf", "Qwen3.5-0.8B-Q4_0.gguf");
    private final Path directory;

    ModelStore(Path directory) {
        this.directory = directory;
    }

    Path directory() {
        return directory;
    }

    boolean isInstalled() {
        return missingBytes() == 0;
    }

    long missingBytes() {
        return Arrays.stream(ModelFile.values()).filter(f -> !isInstalled(f)).mapToLong(f -> f.bytes).sum();
    }

    private boolean isInstalled(ModelFile file) {
        try {
            return Files.size(directory.resolve(file.file)) == file.bytes;
        } catch (IOException e) {
            return false;
        }
    }

    void delete() throws IOException {
        for (ModelFile file : ModelFile.values()) {
            Files.deleteIfExists(directory.resolve(file.file));
            Files.deleteIfExists(partial(file.file));
        }
    }

    /** Downloads what is missing. The progress goes from 0 to 1. */
    void download(DoubleConsumer progress) throws IOException, InterruptedException {
        double total = missingBytes();
        long done = 0;
        for (ModelFile file : ModelFile.values()) {
            if (!isInstalled(file)) {
                long before = done;
                download(file.source, file.file, file.bytes, file.sha256, d -> progress.accept((before + d) / total));
                done += file.bytes;
            }
        }
        for (String old : FORMER_MODELS) {
            Files.deleteIfExists(directory.resolve(old));
            Files.deleteIfExists(partial(old));
        }
    }

    /** Continues an interrupted download. */
    void download(URI source, String file, long bytes, String sha256, LongConsumer progress)
            throws IOException, InterruptedException {
        Files.createDirectories(directory);
        Path partial = partial(file);
        long have = Files.exists(partial) ? Files.size(partial) : 0;
        if (have > bytes) {
            Files.delete(partial);
            have = 0;
        }
        long missing = bytes - have;
        if (Files.getFileStore(directory).getUsableSpace() < missing + (missing >> 4)) {
            throw new IOException("Not enough disk space: " + missing / 1_000_000 + " MB are needed");
        }
        if (missing > 0) {
            try (HttpClient client = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL)
                    .connectTimeout(Duration.ofSeconds(20)).build()) {
                HttpRequest.Builder request = HttpRequest.newBuilder(source).header("User-Agent", "FXIconCreator");
                if (have > 0) {
                    request.header("Range", "bytes=" + have + "-");
                }
                HttpResponse<InputStream> response = client.send(request.build(), HttpResponse.BodyHandlers.ofInputStream());
                try (InputStream in = response.body()) {
                    if (response.statusCode() != 200 && response.statusCode() != 206) {
                        throw new IOException("The server answered with status " + response.statusCode());
                    }
                    boolean resumed = response.statusCode() == 206;
                    long done = resumed ? have : 0;
                    try (OutputStream out = Files.newOutputStream(partial, StandardOpenOption.CREATE,
                            resumed ? StandardOpenOption.APPEND : StandardOpenOption.TRUNCATE_EXISTING)) {
                        byte[] buffer = new byte[BUFFER];
                        for (int n = in.read(buffer); n >= 0 && done <= bytes; n = in.read(buffer)) {
                            out.write(buffer, 0, n);
                            done += n;
                            progress.accept(done);
                        }
                    }
                }
            }
        }
        if (Files.size(partial) < bytes) {
            throw new IOException("The connection was closed too early");
        }
        if (!sha256.equals(hash(partial))) {
            Files.delete(partial);
            throw new HashMismatchException(file);
        }
        Files.move(partial, directory.resolve(file), StandardCopyOption.REPLACE_EXISTING);
    }

    private Path partial(String file) {
        return directory.resolve(file + ".part");
    }

    static String hash(Path file) throws IOException {
        try (InputStream in = Files.newInputStream(file)) {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[BUFFER];
            for (int n = in.read(buffer); n >= 0; n = in.read(buffer)) {
                digest.update(buffer, 0, n);
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
