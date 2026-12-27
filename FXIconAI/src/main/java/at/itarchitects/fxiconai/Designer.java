package at.itarchitects.fxiconai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.request.ResponseFormat;
import dev.langchain4j.model.chat.request.ResponseFormatType;
import dev.langchain4j.model.chat.request.json.JsonRawSchema;
import dev.langchain4j.model.chat.request.json.JsonSchema;
import java.io.IOException;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Asks the model for an icon blueprint and for the best symbols. Every answer is bound to a JSON schema,
 * so the model can only pick from the colors and symbols the app offers.
 */
final class Designer {

    private static final JsonMapper JSON = new JsonMapper();
    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    private static final String DESIGN_PROMPT = """
            You design app icons: one simple symbol on a colored background. The request may be in any language.
            Answer with JSON:
            keywords: 4 English nouns, each one a concrete object that can be drawn and that stands for the app, best first
            color: main background color; if the request names a color, use exactly that one
            color2: second background color for a gradient, usually the same as color or its neighbor
            symbol: color of the symbol, in strong contrast to the background
            tone: normal, dark or light
            shape: rounded, circle or square
            layout: center, ring (symbol inside a ring) or badge (symbol on a disc)

            Example request: an app for hiking tours
            {"keywords":["mountain","compass","map","boot"],"color":"green","color2":"teal","symbol":"white","tone":"normal","shape":"rounded","layout":"center"}
            Example request: Taschenrechner in Schwarz und Orange
            {"keywords":["calculator","abacus","percent","number"],"color":"black","color2":"black","symbol":"orange","tone":"normal","shape":"rounded","layout":"center"}""";

    private static final String CHANGE_PROMPT = """
            You change an app icon. The request may be in any language. Answer with JSON:
            objects: English nouns for the objects the request wants to see instead of the current symbol; [] if it does not name any
            color, color2: background gradient
            symbol: color of the symbol
            tone: normal, dark or light
            shape: rounded, circle or square
            layout: center, ring (symbol inside a ring) or badge (symbol on a disc)
            Copy every value that the request does not mention from the icon.

            Icon: {"color":"green","color2":"teal","symbol":"white","tone":"normal","shape":"rounded","layout":"center"}
            Request: ein Boot statt des Berges
            {"objects":["boat","ship","sail"],"color":"green","color2":"teal","symbol":"white","tone":"normal","shape":"rounded","layout":"center"}
            Request: make it round
            {"objects":[],"color":"green","color2":"teal","symbol":"white","tone":"normal","shape":"circle","layout":"center"}
            Request: viel dunkler
            {"objects":[],"color":"green","color2":"teal","symbol":"white","tone":"dark","shape":"rounded","layout":"center"}
            Request: show a camera
            {"objects":["camera","photo","lens"],"color":"green","color2":"teal","symbol":"white","tone":"normal","shape":"rounded","layout":"center"}""";

    private static final String PICK_PROMPT = """
            You choose the symbols for an app icon. From the numbered list, pick the symbols that show best what the \
            app is about, best first. Answer with JSON: {"picks":[numbers]}""";

    private static final Pattern SYMBOL_WORDS = Pattern.compile("symbol|zeichen|motiv|vordergrund|foreground|glyph",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern BACKGROUND_WORDS = Pattern.compile("hintergrund|background", Pattern.CASE_INSENSITIVE);

    private final ChatModel model;

    Designer(ChatModel model) {
        this.model = model;
    }

    /** @param previous the blueprint to change, or null for a new design */
    JsonNode design(String request, List<String> colors, JsonNode previous) throws IOException {
        List<String> named = ColorWords.in(request, colors);
        if (previous == null) {
            return ask(DESIGN_PROMPT, "Request: " + request,
                    designSchema("keywords", 3, named.isEmpty() ? colors : named, colors, colors), 200);
        }
        ObjectNode icon = previous.deepCopy();
        JsonNode keywords = icon.remove("keywords");
        List<String> background = colors;
        List<String> symbol = colors;
        if (!named.isEmpty()) {
            boolean onlySymbol = SYMBOL_WORDS.matcher(request).find() && !BACKGROUND_WORDS.matcher(request).find();
            background = onlySymbol ? List.of(icon.path("color").asText()) : named;
            symbol = onlySymbol ? named : colors;
        }
        ObjectNode answer = ask(CHANGE_PROMPT, "Icon: " + icon + "\nRequest: " + request,
                designSchema("objects", 0, background, colors, symbol), 200);
        JsonNode objects = answer.remove("objects");
        ObjectNode result = NODES.objectNode();
        result.set("keywords", objects.isEmpty() ? keywords : objects);
        return result.setAll(answer);
    }

    /** Returns up to {@code count} different indexes into the candidates. */
    List<Integer> pick(String request, List<String> candidates, int count) throws IOException {
        StringBuilder user = new StringBuilder("App: ").append(request).append("\nSymbols:");
        for (int i = 0; i < candidates.size(); i++) {
            user.append('\n').append(i + 1).append(' ').append(candidates.get(i));
        }
        int wanted = Math.min(count, candidates.size());
        JsonNode answer = ask(PICK_PROMPT, user.toString(), pickSchema(candidates.size(), wanted), 40);
        return answer.path("picks").valueStream().map(n -> n.asInt() - 1)
                .filter(i -> i >= 0 && i < candidates.size()).distinct().toList();
    }

    private ObjectNode ask(String system, String user, ObjectNode schema, int maxTokens) throws IOException {
        ResponseFormat format = ResponseFormat.builder().type(ResponseFormatType.JSON)
                .jsonSchema(JsonSchema.builder().name("answer").rootElement(JsonRawSchema.from(schema.toString())).build())
                .build();
        String text = model.chat(ChatRequest.builder()
                .messages(SystemMessage.from(system), UserMessage.from(user))
                .responseFormat(format).temperature(0.3).maxOutputTokens(maxTokens).build()).aiMessage().text();
        if (JSON.readTree(text) instanceof ObjectNode answer) {
            return answer;
        }
        throw new IOException("The model did not answer with a JSON object");
    }

    private static ObjectNode designSchema(String nouns, int minimum, List<String> background, List<String> second,
            List<String> symbol) {
        ObjectNode schema = NODES.objectNode().put("type", "object").put("additionalProperties", false);
        ObjectNode properties = schema.putObject("properties");
        ObjectNode words = properties.putObject(nouns).put("type", "array").put("minItems", minimum).put("maxItems", 4);
        words.putObject("items").put("type", "string").put("pattern", "^[a-z]{2,16}$");
        properties.set("color", choice(background));
        properties.set("color2", choice(second));
        properties.set("symbol", choice(symbol));
        properties.set("tone", choice(List.of("normal", "dark", "light")));
        properties.set("shape", choice(List.of("rounded", "circle", "square")));
        properties.set("layout", choice(List.of("center", "ring", "badge")));
        ArrayNode required = schema.putArray("required");
        properties.fieldNames().forEachRemaining(required::add);
        return schema;
    }

    private static ObjectNode pickSchema(int candidates, int count) {
        ObjectNode schema = NODES.objectNode().put("type", "object").put("additionalProperties", false);
        ObjectNode picks = schema.putObject("properties").putObject("picks").put("type", "array")
                .put("minItems", count).put("maxItems", count);
        ArrayNode numbers = picks.putObject("items").putArray("enum");
        for (int i = 1; i <= candidates; i++) {
            numbers.add(i);
        }
        schema.putArray("required").add("picks");
        return schema;
    }

    private static ObjectNode choice(List<String> values) {
        ObjectNode choice = NODES.objectNode();
        ArrayNode options = choice.putArray("enum");
        values.forEach(options::add);
        return choice;
    }
}
