package at.itarchitects.fxiconcreator.ai;

import at.itarchitects.fxiconcreator.ai.Palette.Tone;
import at.itarchitects.fxiconcreator.design.IconDesign.BackgroundShape;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.List;
import java.util.Locale;

/** What the model answers. Missing or unknown values are replaced by defaults, never rejected. */
public record Blueprint(List<String> keywords, Palette color, Palette color2, Palette symbol, Tone tone,
        BackgroundShape shape, Layout layout) {

    enum Layout {
        CENTER, RING, BADGE
    }

    static Blueprint parse(JsonNode json) {
        List<String> keywords = json.path("keywords").valueStream().map(n -> n.asText().strip())
                .filter(w -> !w.isEmpty()).distinct().toList();
        Palette color = Palette.byName(json.path("color").asText()).orElse(Palette.BLUE);
        return new Blueprint(keywords, color,
                Palette.byName(json.path("color2").asText()).orElse(color),
                Palette.byName(json.path("symbol").asText()).orElse(Palette.WHITE),
                choice(Tone.class, json.path("tone").asText(), Tone.NORMAL),
                choice(BackgroundShape.class, json.path("shape").asText(), BackgroundShape.ROUNDED),
                choice(Layout.class, json.path("layout").asText(), Layout.CENTER));
    }

    ObjectNode toJson() {
        ObjectNode json = JsonNodeFactory.instance.objectNode();
        keywords.forEach(json.putArray("keywords")::add);
        return json.put("color", name(color)).put("color2", name(color2)).put("symbol", name(symbol))
                .put("tone", name(tone)).put("shape", name(shape)).put("layout", name(layout));
    }

    private static <E extends Enum<E>> E choice(Class<E> type, String text, E fallback) {
        for (E value : type.getEnumConstants()) {
            if (value.name().equalsIgnoreCase(text)) {
                return value;
            }
        }
        return fallback;
    }

    private static String name(Enum<?> value) {
        return value.name().toLowerCase(Locale.ROOT);
    }
}
