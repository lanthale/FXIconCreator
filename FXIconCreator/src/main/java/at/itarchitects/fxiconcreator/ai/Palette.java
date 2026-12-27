package at.itarchitects.fxiconcreator.ai;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import javafx.scene.paint.Color;

/** The colors the model can choose from. Each comes with a deeper shade that makes a good gradient. */
public enum Palette {
    RED("#E53935", "#B71C1C"), ORANGE("#FB8C00", "#E65100"), AMBER("#FFB300", "#FF8F00"),
    YELLOW("#FDD835", "#F9A825"), LIME("#9CCC65", "#558B2F"), GREEN("#43A047", "#1B5E20"),
    TEAL("#00A08F", "#00564D"), CYAN("#00B8D4", "#00718A"), BLUE("#1E88E5", "#0D47A1"),
    NAVY("#23457E", "#0B1D3F"), INDIGO("#4C5FD0", "#1F2A85"), PURPLE("#9333C7", "#4A148C"),
    PINK("#EC407A", "#AD1457"), BROWN("#8D6248", "#4A2C20"), BEIGE("#EFE3CC", "#D3BE96"),
    GRAY("#8496A0", "#455A64"), BLACK("#2E2E32", "#0A0A0C"), WHITE("#FFFFFF", "#DFE4EA");

    enum Tone {
        NORMAL, DARK, LIGHT
    }

    private final Color base;
    private final Color deep;

    Palette(String base, String deep) {
        this.base = Color.web(base);
        this.deep = Color.web(deep);
    }

    static List<String> names() {
        return Arrays.stream(values()).map(p -> p.name().toLowerCase(Locale.ROOT)).toList();
    }

    static Optional<Palette> byName(String name) {
        return Arrays.stream(values()).filter(p -> p.name().equalsIgnoreCase(name)).findFirst();
    }

    Color base(Tone tone) {
        return shade(base, tone);
    }

    Color deep(Tone tone) {
        return shade(deep, tone);
    }

    /** Colors that blend well: neighbors on the color wheel, or both without a hue. */
    boolean blendsWith(Palette other) {
        boolean gray = base.getSaturation() < 0.2;
        if (gray || other.base.getSaturation() < 0.2) {
            return gray && other.base.getSaturation() < 0.2 && Math.abs(base.getBrightness() - other.base.getBrightness()) < 0.5;
        }
        double distance = Math.abs(base.getHue() - other.base.getHue());
        return Math.min(distance, 360 - distance) <= 65;
    }

    private static Color shade(Color color, Tone tone) {
        return switch (tone) {
            case NORMAL -> color;
            case DARK -> color.interpolate(Color.BLACK, 0.4);
            case LIGHT -> color.interpolate(Color.WHITE, 0.3);
        };
    }
}
