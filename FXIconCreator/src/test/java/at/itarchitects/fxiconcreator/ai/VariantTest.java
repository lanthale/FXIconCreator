package at.itarchitects.fxiconcreator.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import at.itarchitects.fxiconcreator.design.IconDesign;
import at.itarchitects.fxiconcreator.design.IconDesign.Glyph;
import com.fasterxml.jackson.databind.json.JsonMapper;
import java.util.List;
import javafx.scene.paint.Color;
import org.junit.jupiter.api.Test;

class VariantTest {

    @Test
    void replacesMissingOrUnknownValues() throws Exception {
        for (String json : List.of("{}", "[]", "{\"color\":\"ultraviolet\",\"shape\":5,\"keywords\":\"sun\",\"layout\":null}")) {
            Blueprint b = Blueprint.parse(new JsonMapper().readTree(json));
            assertEquals(Palette.BLUE, b.color());
            assertEquals(Blueprint.Layout.CENTER, b.layout());
            assertTrue(b.keywords().isEmpty());
            assertEquals(3, Variant.create(b, List.of("mdi2s-star")).size());
        }
        Blueprint b = Blueprint.parse(new JsonMapper().readTree("""
                {"keywords":["a","a","b"],"color":"red","color2":"orange","symbol":"black","tone":"dark","shape":"circle","layout":"ring"}"""));
        assertEquals(List.of("a", "b"), b.keywords());
        assertEquals(b, Blueprint.parse(b.toJson()));
    }

    /** Whatever the model combines, the symbol has to be visible. */
    @Test
    void symbolsAreAlwaysReadable() {
        for (Palette color : Palette.values()) {
            for (Palette symbol : Palette.values()) {
                for (Palette.Tone tone : Palette.Tone.values()) {
                    Blueprint b = new Blueprint(List.of("x"), color, symbol, symbol, tone,
                            IconDesign.BackgroundShape.ROUNDED, Blueprint.Layout.CENTER);
                    for (Variant v : Variant.create(b, List.of("mdi2s-star"))) {
                        Color glyph = ((Glyph) v.design().layers().getLast()).color();
                        IconDesign.Background background = v.design().background();
                        double contrast = IconDesign.contrast(glyph, background.start());
                        if (background.end() != null) {
                            contrast = Math.min(contrast, IconDesign.contrast(glyph, background.end()));
                        }
                        assertTrue(contrast >= 2.2, color + " " + symbol + " " + tone + ": " + contrast);
                    }
                }
            }
        }
    }

    @Test
    void onlyNeighborsBlend() {
        assertTrue(Palette.PURPLE.blendsWith(Palette.PINK));
        assertTrue(Palette.BLUE.blendsWith(Palette.CYAN));
        assertFalse(Palette.RED.blendsWith(Palette.GREEN));
        assertFalse(Palette.BLACK.blendsWith(Palette.PINK));
        assertFalse(Palette.BLACK.blendsWith(Palette.WHITE));
    }
}
