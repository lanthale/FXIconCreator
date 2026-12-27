package at.itarchitects.fxiconcreator.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Uses a small Java program in place of the worker. */
class AiClientTest {

    private static final String FAKE = """
            void main() throws Exception {
                var in = new java.io.BufferedReader(new java.io.InputStreamReader(System.in));
                for (String line = in.readLine(); line != null; line = in.readLine()) {
                    String id = line.replaceAll(".*\\"id\\":(\\\\d+).*", "$1");
                    if (line.contains("crash")) System.exit(3);
                    if (line.contains("hang")) continue;
                    if (line.contains("fail")) { System.out.println("{\\"id\\":" + id + ",\\"type\\":\\"error\\",\\"message\\":\\"no\\"}"); continue; }
                    System.out.println("this is not JSON");
                    System.out.println("{\\"id\\":" + id + ",\\"type\\":\\"progress\\",\\"done\\":1}");
                    System.out.println("{\\"id\\":" + id + ",\\"type\\":\\"result\\"}");
                }
            }
            """;

    @TempDir
    Path dir;
    private AiClient client;

    @BeforeEach
    void setUp() throws IOException {
        Path source = Files.writeString(dir.resolve("Fake.java"), FAKE);
        client = new AiClient(List.of(Path.of(System.getProperty("java.home"), "bin", "java").toString(), source.toString()));
    }

    @AfterEach
    void tearDown() {
        client.close();
    }

    private static ObjectNode request(String command) {
        return JsonNodeFactory.instance.objectNode().put("cmd", command);
    }

    @Test
    void deliversProgressResultsAndErrors() throws Exception {
        List<Object> progress = new ArrayList<>();
        assertEquals("result", client.send(request("ok"), progress::add).get(30, TimeUnit.SECONDS).path("type").asText());
        assertEquals(1, progress.size());
        ExecutionException e = assertThrows(ExecutionException.class,
                () -> client.send(request("fail"), p -> { }).get(30, TimeUnit.SECONDS));
        assertEquals("no", e.getCause().getMessage());
    }

    @Test
    void failsPendingRequestsAndRestartsAfterACrash() throws Exception {
        ExecutionException e = assertThrows(ExecutionException.class,
                () -> client.send(request("crash"), p -> { }).get(30, TimeUnit.SECONDS));
        assertInstanceOf(AiClient.WorkerException.class, e.getCause());
        client.close();
        assertEquals("result", client.send(request("ok"), p -> { }).get(30, TimeUnit.SECONDS).path("type").asText());
    }

    @Test
    void closingCancelsRunningRequests() {
        CompletableFuture<?> running = client.send(request("hang"), p -> { });
        client.close();
        assertThrows(ExecutionException.class, () -> running.get(30, TimeUnit.SECONDS));
        assertTrue(running.isCompletedExceptionally());
    }

    @Test
    void reportsAMissingProgram() {
        AiClient missing = new AiClient(List.of(dir.resolve("nothing").toString()));
        ExecutionException e = assertThrows(ExecutionException.class,
                () -> missing.send(request("ok"), p -> { }).get(5, TimeUnit.SECONDS));
        assertInstanceOf(IOException.class, e.getCause());
    }
}
