package at.itarchitects.fxiconcreator.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Talks to the worker process with one JSON object per line. Starts it with the first request. */
final class AiClient implements AutoCloseable {

    static final class WorkerException extends IOException {

        private static final long serialVersionUID = 1L;

        WorkerException(String message) {
            super(message);
        }
    }

    private record Pending(CompletableFuture<JsonNode> result, Consumer<JsonNode> progress) {
    }

    private static final Logger LOG = Logger.getLogger(AiClient.class.getName());
    private static final JsonMapper JSON = new JsonMapper();

    private final List<String> command;
    private final AtomicInteger ids = new AtomicInteger();
    private Process process;
    private Map<Integer, Pending> pending = Map.of();

    AiClient(List<String> command) {
        this.command = List.copyOf(command);
    }

    /** The future fails with a {@link WorkerException} if the worker reports an error or ends. */
    synchronized CompletableFuture<JsonNode> send(ObjectNode request, Consumer<JsonNode> progress) {
        CompletableFuture<JsonNode> result = new CompletableFuture<>();
        try {
            if (process == null || !process.isAlive()) {
                start();
            }
            int id = ids.incrementAndGet();
            pending.put(id, new Pending(result, progress));
            OutputStream out = process.getOutputStream();
            out.write((request.put("id", id) + "\n").getBytes(StandardCharsets.UTF_8));
            out.flush();
        } catch (IOException e) {
            result.completeExceptionally(e);
        }
        return result;
    }

    private void start() throws IOException {
        Process started = new ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.DISCARD).start();
        Map<Integer, Pending> requests = new ConcurrentHashMap<>();
        process = started;
        pending = requests;
        Thread.ofPlatform().daemon().name("ai-worker").start(() -> {
            try (BufferedReader reader = started.inputReader(StandardCharsets.UTF_8)) {
                for (String line = reader.readLine(); line != null; line = reader.readLine()) {
                    receive(line, requests);
                }
            } catch (IOException e) {
                LOG.log(Level.FINE, "Worker output closed", e);
            }
            requests.values().forEach(p -> p.result().completeExceptionally(new WorkerException("The AI process has ended")));
        });
    }

    private static void receive(String line, Map<Integer, Pending> requests) {
        JsonNode message;
        try {
            message = JSON.readTree(line);
        } catch (IOException e) {
            LOG.log(Level.WARNING, "Unexpected worker output: {0}", line);
            return;
        }
        int id = message.path("id").asInt();
        Pending request = requests.get(id);
        if (request == null) {
            return;
        }
        switch (message.path("type").asText()) {
            case "progress" -> request.progress().accept(message);
            case "result" -> {
                requests.remove(id);
                request.result().complete(message);
            }
            default -> {
                requests.remove(id);
                request.result().completeExceptionally(new WorkerException(message.path("message").asText()));
            }
        }
    }

    /** Ends the process, which cancels everything and frees its memory. The next request starts a new one. */
    @Override
    public synchronized void close() {
        if (process != null) {
            process.destroyForcibly();
            process = null;
        }
    }
}
