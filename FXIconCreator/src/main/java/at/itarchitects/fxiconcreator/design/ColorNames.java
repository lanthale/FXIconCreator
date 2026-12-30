package at.itarchitects.fxiconcreator.design;

import at.itarchitects.fxiconcreator.design.IconDesign.Background;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javafx.scene.paint.Color;

/** English words for colors. "red" is a red that looks good on an icon, not the pure one of the web. */
public final class ColorNames {

    private static final Map<String, Color> COLORS = Map.ofEntries(
            Map.entry("blue", Color.web("#3f86c6")), Map.entry("navy", Color.web("#24477a")),
            Map.entry("turquoise", Color.web("#34a3a3")), Map.entry("teal", Color.web("#3d8fa3")),
            Map.entry("cyan", Color.web("#3aa9c4")), Map.entry("green", Color.web("#3c9a72")),
            Map.entry("mint", Color.web("#7cc8a6")), Map.entry("olive", Color.web("#7d8544")),
            Map.entry("purple", Color.web("#8a6cc9")), Map.entry("violet", Color.web("#8a6cc9")),
            Map.entry("lilac", Color.web("#ac95dc")), Map.entry("lavender", Color.web("#ac95dc")),
            Map.entry("pink", Color.web("#d9769f")), Map.entry("magenta", Color.web("#c04f94")),
            Map.entry("red", Color.web("#cf5f58")), Map.entry("orange", Color.web("#d9813f")),
            Map.entry("yellow", Color.web("#efc84a")), Map.entry("gold", Color.web("#dcaa3a")),
            Map.entry("golden", Color.web("#dcaa3a")), Map.entry("beige", Color.web("#e2d3b5")),
            Map.entry("brown", Color.web("#8f6243")), Map.entry("gray", Color.web("#7c828d")),
            Map.entry("grey", Color.web("#7c828d")), Map.entry("silver", Color.web("#c3c8d0")),
            Map.entry("graphite", Color.web("#50545e")), Map.entry("black", Color.web("#24262c")),
            Map.entry("white", Color.WHITE));
    /** One word or more that name a color. Group 1 says how it differs from the usual one, group 2 is the color. */
    public static final Pattern PATTERN = Pattern.compile("(?i)\\b(?:(very dark|very light|dark|deep|light|pale|soft|pastel"
            + "|bright|vivid|strong|muted)[ -]?)?(" + String.join("|", COLORS.keySet()) + ")\\b");
    private static final Pattern HEX = Pattern.compile("#[0-9a-fA-F]{6}");

    private ColorNames() {
    }

    /** Finds the last color in a text such as "a dark red". "blue green" is a green. */
    public static Optional<Color> find(String text) {
        Matcher hex = HEX.matcher(text);
        if (hex.find()) {
            return Optional.of(Color.web(hex.group()));
        }
        Color found = null;
        for (Matcher m = PATTERN.matcher(text); m.find();) {
            found = vary(COLORS.get(m.group(2).toLowerCase(Locale.ROOT)),
                    m.group(1) == null ? "" : m.group(1).toLowerCase(Locale.ROOT));
        }
        if (found == null) {
            try {
                found = Color.web(text.replaceAll("[^\\p{L}]", "")); // the names of the web, such as "salmon"
            } catch (IllegalArgumentException e) {
                return Optional.empty();
            }
        }
        return Optional.of(found).filter(Color::isOpaque);
    }

    private static Color vary(Color color, String how) {
        return switch (how) {
            case "very dark" -> color.deriveColor(0, 1.15, 0.42, 1);
            case "dark", "deep" -> color.deriveColor(0, 1.15, 0.62, 1);
            case "very light" -> color.interpolate(Color.WHITE, 0.75);
            case "light", "pale", "soft", "pastel" -> color.interpolate(Color.WHITE, 0.5);
            case "bright", "vivid", "strong" -> color.deriveColor(0, 1.35, 1.12, 1);
            case "muted" -> color.deriveColor(0, 0.65, 1, 1);
            default -> color;
        };
    }

    /**
     * Changes a background as told: "dark red", "blue to green", or "darker", "lighter", "stronger" and "calmer"
     * than it is. Empty if the words mean no color.
     */
    public static Optional<Background> background(Background now, String words) {
        String text = words.toLowerCase(Locale.ROOT).strip();
        switch (text) {
            case "darker":
                return Optional.of(derive(now, 1.05, 0.72));
            case "lighter", "brighter":
                return Optional.of(derive(now, 0.85, 1.28));
            case "stronger":
                return Optional.of(derive(now, 1.35, 1.08));
            case "calmer":
                return Optional.of(derive(now, 0.65, 0.97));
            default:
                String[] ends = text.split("\\s+to\\s+", 2);
                Optional<Color> top = find(ends[0]);
                if (ends.length == 2) {
                    Optional<Color> bottom = find(ends[1]);
                    if (top.isPresent() && bottom.isPresent()) {
                        return Optional.of(new Background(now.shape(), top.get(), bottom.get(), now.angle()));
                    }
                }
                return top.map(c -> new Background(now.shape(), c,
                        c.deriveColor(0, 1.1, IconDesign.luminance(c) > 0.5 ? 0.88 : 0.66, 1), now.angle()));
        }
    }

    private static Background derive(Background now, double saturation, double brightness) {
        return new Background(now.shape(), now.start().deriveColor(0, saturation, brightness, 1),
                now.end() == null ? null : now.end().deriveColor(0, saturation, brightness, 1), now.angle());
    }
}
