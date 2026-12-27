package at.itarchitects.fxiconcreator.design;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import javafx.scene.shape.Path;
import javafx.scene.shape.PathElement;
import javafx.scene.shape.Rectangle;
import javafx.scene.shape.Shape;
import javafx.scene.text.Font;
import javafx.scene.text.Text;
import org.kordamp.ikonli.IkonHandler;

/** Converts icon font glyphs to paths, so no export depends on an installed font. */
final class GlyphOutlines {

    private static final double FONT_SIZE = 1000;
    private static final Map<String, Font> FONTS = new ConcurrentHashMap<>();
    private static final Map<String, List<PathElement>> CACHE = new ConcurrentHashMap<>();

    private GlyphOutlines() {
    }

    static Shape outline(String literal) {
        Path path = new Path(CACHE.computeIfAbsent(literal, GlyphOutlines::load));
        path.setStroke(null);
        return path;
    }

    /** Some icons of the FluentUI packs point to empty glyphs. */
    static boolean exists(String literal) {
        try {
            CACHE.computeIfAbsent(literal, GlyphOutlines::load);
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static List<PathElement> load(String literal) {
        IkonHandler handler = IkonCatalog.handlerFor(literal);
        Text text = new Text(Character.toString(handler.resolve(literal).getCode()));
        text.setFont(FONTS.computeIfAbsent(handler.getFontFamily(), family -> loadFont(handler)));
        if (Shape.subtract(text, new Rectangle(0, 0)) instanceof Path path && !path.getElements().isEmpty()) {
            return List.copyOf(path.getElements());
        }
        throw new IllegalArgumentException("The icon " + literal + " has no outline");
    }

    private static Font loadFont(IkonHandler handler) {
        try (InputStream in = handler.getFontResourceAsStream()) {
            Font font = Font.loadFont(in, FONT_SIZE);
            if (font == null) {
                throw new IllegalStateException("Could not load the font " + handler.getFontFamily());
            }
            return font;
        } catch (IOException e) {
            throw new IllegalStateException("Could not load the font " + handler.getFontFamily(), e);
        }
    }
}
