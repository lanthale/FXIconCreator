package at.itarchitects.fxiconcreator.ai;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Random;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ModelStoreTest {

    @TempDir
    Path dir;
    private final byte[] content = new byte[3_000_000];
    private final AtomicReference<String> range = new AtomicReference<>();
    private HttpServer server;
    private URI source;
    private String hash;

    @BeforeEach
    void startServer() throws IOException {
        new Random(1).nextBytes(content);
        Path file = Files.write(dir.resolve("original"), content);
        hash = ModelStore.hash(file);
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            range.set(exchange.getRequestHeaders().getFirst("Range"));
            int from = range.get() == null ? 0 : Integer.parseInt(range.get().replaceAll("\\D", ""));
            exchange.sendResponseHeaders(from == 0 ? 200 : 206, content.length - from);
            exchange.getResponseBody().write(content, from, content.length - from);
            exchange.close();
        });
        server.start();
        source = URI.create("http://localhost:" + server.getAddress().getPort() + "/model");
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    @Test
    void downloadsAndReportsProgress() throws Exception {
        long[] last = {0};
        new ModelStore(dir).download(source, "m.gguf", content.length, hash, d -> last[0] = d);
        assertArrayEquals(content, Files.readAllBytes(dir.resolve("m.gguf")));
        assertEquals(content.length, last[0]);
    }

    @Test
    void continuesAnInterruptedDownload() throws Exception {
        Files.write(dir.resolve("m.gguf.part"), Arrays.copyOf(content, 1_000_000));
        new ModelStore(dir).download(source, "m.gguf", content.length, hash, d -> { });
        assertEquals("bytes=1000000-", range.get());
        assertArrayEquals(content, Files.readAllBytes(dir.resolve("m.gguf")));
    }

    @Test
    void rejectsDamagedFiles() {
        assertThrows(ModelStore.HashMismatchException.class,
                () -> new ModelStore(dir).download(source, "m.gguf", content.length, "00", d -> { }));
        assertFalse(Files.exists(dir.resolve("m.gguf")));
        assertFalse(Files.exists(dir.resolve("m.gguf.part")));
    }
}
