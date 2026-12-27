package at.itarchitects.fxiconcreator.ai;

import at.itarchitects.fxiconcreator.ai.Blueprint.Layout;
import at.itarchitects.fxiconcreator.design.IconDesign;
import at.itarchitects.fxiconcreator.design.IconDesign.Background;
import at.itarchitects.fxiconcreator.design.IconDesign.BackgroundShape;
import at.itarchitects.fxiconcreator.design.IconDesign.Form;
import at.itarchitects.fxiconcreator.design.IconDesign.FormKind;
import at.itarchitects.fxiconcreator.design.IconDesign.Glyph;
import at.itarchitects.fxiconcreator.design.IconDesign.Layer;
import at.itarchitects.fxiconcreator.design.IconDesign.Placement;
import java.util.ArrayList;
import java.util.List;
import javafx.scene.paint.Color;

/** One proposal: the finished design and what is needed to refine it. */
public record Variant(IconDesign design, Blueprint blueprint, String symbol) {

    private static final double MIN_CONTRAST = 3;

    /** Three takes on one blueprint. If there are fewer symbols than that, they are used again. */
    static List<Variant> create(Blueprint blueprint, List<String> symbols) {
        List<Variant> result = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            String symbol = symbols.get(i % symbols.size());
            result.add(new Variant(draw(blueprint, symbol, i), blueprint, symbol));
        }
        return List.copyOf(result);
    }

    /** @param take 0 follows the blueprint exactly, 1 changes the gradient, 2 is flat */
    private static IconDesign draw(Blueprint b, String literal, int take) {
        Color start = b.color().base(b.tone());
        Color end = switch (take) {
            case 0 -> b.color2() != b.color() && b.color().blendsWith(b.color2())
                    ? b.color2().base(b.tone()) : b.color().deep(b.tone());
            case 1 -> b.color().deep(b.tone());
            default -> null;
        };
        Background background = new Background(b.shape(), start, end, take == 1 ? 45 : 90);
        Color symbol = readable(b.symbol().base(Palette.Tone.NORMAL), start, end);

        double fit = b.shape() == BackgroundShape.CIRCLE ? 0.88 : 1;
        List<Layer> layers = switch (b.layout()) {
            case CENTER -> List.of(new Glyph(literal, symbol, centered(0.58 * fit)));
            case RING -> List.of(new Form(FormKind.RING, symbol, centered(0.8 * fit)),
                    new Glyph(literal, symbol, centered(0.38 * fit)));
            case BADGE -> List.of(new Form(FormKind.CIRCLE, symbol, centered(0.76 * fit)),
                    new Glyph(literal, readable(end == null ? start : end, symbol, null), centered(0.46 * fit)));
        };
        return new IconDesign(background, layers);
    }

    private static Placement centered(double size) {
        return new Placement(0.5, 0.5, size);
    }

    /** The wanted color if it stands out from both ends of the background, otherwise white or near-black. */
    static Color readable(Color wanted, Color start, Color end) {
        if (contrast(wanted, start, end) >= MIN_CONTRAST) {
            return wanted;
        }
        Color dark = Palette.BLACK.deep(Palette.Tone.NORMAL);
        double white = contrast(Color.WHITE, start, end);
        // White looks better on strong colors, so it does not need to win, only to be readable.
        return white >= MIN_CONTRAST || white >= contrast(dark, start, end) ? Color.WHITE : dark;
    }

    private static double contrast(Color color, Color start, Color end) {
        double first = IconDesign.contrast(color, start);
        return end == null ? first : Math.min(first, IconDesign.contrast(color, end));
    }
}
