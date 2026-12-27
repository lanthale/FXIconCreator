package at.itarchitects.fxiconai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;

/**
 * Reads one JSON request per line from stdin and answers on stdout:
 * {@code {"id":1,"type":"progress"|"result"|"error",...}}. There is no cancel request: the app ends the
 * process instead, which also frees all memory. The worker ends itself when stdin closes, so it never
 * outlives the app.
 */
public final class Worker {

    /** Creates the model behind a designer. Tests replace it. */
    interface EngineFactory {

        Session open(Path file);
    }

    interface Session extends AutoCloseable {

        Designer designer();

        @Override
        void close();
    }

    private static final JsonMapper JSON = new JsonMapper();
    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    private static final String QUIT = "";
    private static final Duration QUIT_TIMEOUT = Duration.ofSeconds(10);

    private final ModelStore store;
    private final EngineFactory engines;
    private final PrintStream out;
    private final boolean nativeLibrary;
    private Model loaded;
    private Session session;

    Worker(ModelStore store, EngineFactory engines, boolean nativeLibrary, PrintStream out) {
        this.store = store;
        this.engines = engines;
        this.nativeLibrary = nativeLibrary;
        this.out = out;
    }

    /** @param args the folder for models */
    public static void main(String[] args) throws InterruptedException {
        PrintStream out = new PrintStream(System.out, true, StandardCharsets.UTF_8);
        System.setOut(System.err); // libraries must not write into the protocol
        Worker worker = new Worker(new ModelStore(Path.of(args[0])), Worker::open, findLibrary(), out);
        BlockingQueue<String> requests = new LinkedBlockingQueue<>();
        InputStream in = System.in;
        Thread.ofPlatform().daemon().start(() -> {
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                for (String line = reader.readLine(); line != null; line = reader.readLine()) {
                    requests.add(line);
                }
            } catch (IOException e) {
                System.err.println("stdin failed: " + e);
            }
            requests.add(QUIT);
            try {
                Thread.sleep(QUIT_TIMEOUT);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            Runtime.getRuntime().halt(1); // the model is still busy
        });
        for (String line = requests.take(); !line.equals(QUIT); line = requests.take()) {
            worker.handle(line);
        }
        worker.unload(); // llama.cpp crashes if the process ends while a model is loaded
        System.exit(0);
    }

    /**
     * On its first start on a Mac, llama.cpp compiles its shaders, which takes up to half a minute; macOS
     * keeps the result. Nobody has to wait for that before the first design, so it runs in the background.
     */
    private static boolean findLibrary() {
        if (!System.getProperty("os.name").startsWith("Mac")) {
            return Engine.isAvailable();
        }
        Thread.ofPlatform().daemon().start(Engine::isAvailable);
        return System.getProperty("os.arch").equals("aarch64");
    }

    private static Session open(Path file) {
        Engine engine = new Engine(file);
        return new Session() {
            @Override
            public Designer designer() {
                return engine.designer();
            }

            @Override
            public void close() {
                engine.close();
            }
        };
    }

    void handle(String line) {
        int id = 0;
        try {
            JsonNode request = JSON.readTree(line);
            id = request.path("id").asInt();
            ObjectNode answer = switch (request.path("cmd").asText()) {
                case "probe" -> probe();
                case "download" -> download(id, model(request));
                case "delete" -> delete(model(request));
                case "design" -> design(request);
                case "pick" -> pick(request);
                default -> throw new IllegalArgumentException("Unknown command");
            };
            send(id, "result", answer);
        } catch (Exception | LinkageError | OutOfMemoryError e) {
            e.printStackTrace();
            String message = e.getMessage() == null ? e.toString() : e.getMessage();
            send(id, "error", NODES.objectNode().put("message", message));
        }
    }

    private ObjectNode probe() {
        Hardware hardware = Hardware.probe(nativeLibrary);
        Advisor.Advice advice = Advisor.advise(hardware);
        ObjectNode answer = NODES.objectNode();
        answer.put("recommended", advice.model().map(m -> m.id).orElse(null));
        answer.put("reason", advice.reason().name());
        answer.put("usable", nativeLibrary);
        answer.put("totalMemory", hardware.totalMemory());
        answer.put("freeMemory", hardware.freeMemory());
        answer.put("bandwidth", Math.round(hardware.bandwidth()));
        ArrayNode models = answer.putArray("models");
        for (Model model : Model.largestFirst()) {
            models.addObject().put("id", model.id).put("label", model.label).put("bytes", model.bytes)
                    .put("installed", store.isInstalled(model))
                    .put("smaller", model.nextSmaller().map(m -> m.id).orElse(null));
        }
        return answer;
    }

    private ObjectNode download(int id, Model model) throws IOException, InterruptedException {
        long[] last = {0};
        store.download(model, done -> {
            long now = System.nanoTime();
            if (now - last[0] > 200_000_000 || done == model.bytes) {
                last[0] = now;
                send(id, "progress", NODES.objectNode().put("done", done).put("total", model.bytes));
            }
        });
        return NODES.objectNode();
    }

    private ObjectNode delete(Model model) throws IOException {
        if (model == loaded) {
            unload();
        }
        store.delete(model);
        return NODES.objectNode();
    }

    private ObjectNode design(JsonNode request) throws IOException {
        Designer designer = load(model(request));
        JsonNode previous = request.path("previous").isObject() ? request.get("previous") : null;
        long start = System.nanoTime();
        JsonNode blueprint = designer.design(request.path("text").asText(), strings(request.path("colors")), previous);
        ObjectNode answer = NODES.objectNode().put("seconds", (System.nanoTime() - start) / 1e9);
        answer.set("blueprint", blueprint);
        return answer;
    }

    private ObjectNode pick(JsonNode request) throws IOException {
        List<Integer> picks = load(model(request)).pick(request.path("text").asText(),
                strings(request.path("candidates")), request.path("count").asInt(3));
        ObjectNode answer = NODES.objectNode();
        picks.forEach(answer.putArray("picks")::add);
        return answer;
    }

    private Designer load(Model model) throws IOException {
        if (model != loaded) {
            unload();
            if (!store.isInstalled(model)) {
                throw new IOException("The model " + model.label + " has not been downloaded");
            }
            session = engines.open(store.path(model));
            loaded = model;
        }
        return session.designer();
    }

    private void unload() {
        if (session != null) {
            session.close();
        }
        session = null;
        loaded = null;
    }

    private static Model model(JsonNode request) {
        return Model.byId(request.path("model").asText());
    }

    private static List<String> strings(JsonNode array) {
        List<String> result = new ArrayList<>();
        array.forEach(n -> result.add(n.asText()));
        return result;
    }

    private synchronized void send(int id, String type, ObjectNode content) {
        ObjectNode message = NODES.objectNode().put("id", id).put("type", type);
        message.setAll(content);
        out.println(message);
    }
}
