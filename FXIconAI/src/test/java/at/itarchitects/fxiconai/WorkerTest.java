package at.itarchitects.fxiconai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.json.JsonMapper;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.request.json.JsonRawSchema;
import dev.langchain4j.model.chat.response.ChatResponse;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Runs the protocol against a model that gives prepared answers. */
class WorkerTest {

    @TempDir
    Path dir;
    private final List<ChatRequest> requests = new ArrayList<>();
    private String reply = "{}";
    private int opened;
    private int closed;

    private JsonNode send(Worker worker, ByteArrayOutputStream out, String request) throws IOException {
        out.reset();
        worker.handle(request);
        return new JsonMapper().readTree(out.toString(StandardCharsets.UTF_8));
    }

    private Worker worker(ByteArrayOutputStream out) {
        ChatModel fake = new ChatModel() {
            @Override
            public ChatResponse doChat(ChatRequest request) {
                requests.add(request);
                return ChatResponse.builder().aiMessage(AiMessage.from(reply)).build();
            }
        };
        return new Worker(new ModelStore(dir), file -> {
            opened++;
            return new Worker.Session() {
                @Override
                public Designer designer() {
                    return new Designer(fake);
                }

                @Override
                public void close() {
                    closed++;
                }
            };
        }, true, new PrintStream(out, true, StandardCharsets.UTF_8));
    }

    private void install(Model model) throws IOException {
        try (RandomAccessFile file = new RandomAccessFile(dir.resolve(model.file).toFile(), "rw")) {
            file.setLength(model.bytes); // sparse
        }
    }

    @Test
    void designsWithTheColorsFromTheRequest() throws IOException {
        install(Model.QWEN_0_8B);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Worker worker = worker(out);
        reply = "{\"keywords\":[\"sun\"]}";
        String request = "{\"id\":7,\"cmd\":\"design\",\"model\":\"qwen3.5-0.8b\",\"text\":\"Wetter in Blau\",\"colors\":[\"red\",\"blue\"]}";
        JsonNode answer = send(worker, out, request);
        assertEquals(7, answer.path("id").asInt());
        assertEquals("result", answer.path("type").asText());
        assertEquals("sun", answer.at("/blueprint/keywords/0").asText());
        JsonRawSchema schema = (JsonRawSchema) requests.get(0).responseFormat().jsonSchema().rootElement();
        JsonNode properties = new JsonMapper().readTree(schema.schema()).path("properties");
        assertEquals("[\"blue\"]", properties.at("/color/enum").toString());
        assertEquals("[\"red\",\"blue\"]", properties.at("/symbol/enum").toString());
        send(worker, out, request);
        assertEquals(1, opened, "the model stays loaded");
    }

    @Test
    void picksOnlyExistingCandidatesOnce() throws IOException {
        install(Model.QWEN_0_8B);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        reply = "{\"picks\":[2,2,9]}";
        JsonNode answer = send(worker(out), out,
                "{\"id\":1,\"cmd\":\"pick\",\"model\":\"qwen3.5-0.8b\",\"text\":\"x\",\"candidates\":[\"a\",\"b\",\"c\"],\"count\":3}");
        assertEquals("[1]", answer.path("picks").toString());
    }

    @Test
    void reportsErrorsAndKeepsRunning() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Worker worker = worker(out);
        assertEquals("error", send(worker, out, "no json").path("type").asText());
        assertEquals("error", send(worker, out, "{\"id\":2,\"cmd\":\"nonsense\"}").path("type").asText());
        JsonNode missing = send(worker, out, "{\"id\":3,\"cmd\":\"design\",\"model\":\"qwen3-1.7b\",\"text\":\"x\"}");
        assertTrue(missing.path("message").asText().contains("not been downloaded"));
        JsonNode probe = send(worker, out, "{\"id\":4,\"cmd\":\"probe\"}");
        assertEquals("result", probe.path("type").asText());
        assertEquals(3, probe.path("models").size());
        assertTrue(probe.path("totalMemory").asLong() > 0);
    }

    @Test
    void deletingUnloadsTheModel() throws IOException {
        install(Model.QWEN_0_8B);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Worker worker = worker(out);
        send(worker, out, "{\"id\":1,\"cmd\":\"design\",\"model\":\"qwen3.5-0.8b\",\"text\":\"x\",\"colors\":[\"red\"]}");
        assertEquals("result", send(worker, out, "{\"id\":2,\"cmd\":\"delete\",\"model\":\"qwen3.5-0.8b\"}").path("type").asText());
        assertEquals(1, closed);
    }
}
