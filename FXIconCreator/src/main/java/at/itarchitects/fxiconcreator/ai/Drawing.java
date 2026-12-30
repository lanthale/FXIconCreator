package at.itarchitects.fxiconcreator.ai;

import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * A picture from the image model.
 *
 * @param png the file as the model wrote it
 * @param description what the picture shows, including later changes
 * @param parts objects of a symbol that have a color of their own, as #rrggbb; all others are white
 * @param size width and height in pixels
 */
public record Drawing(byte[] png, String description, Style style, Map<String, String> parts, long seed, int size) {

    /** Large enough to judge a proposal, and four times faster than the full size. */
    public static final int DRAFT = 512;
    public static final int FULL = 1024;

    public enum Style {
        SYMBOL("Minimalist pictogram that combines several symbols into one sign: %s." + Style.ALL_PARTS + " Solid pure white"
                + " silhouettes with a few clean cut-out details, geometric shapes, rounded corners, perfectly flat, centered,"
                + " large." + Style.ON_BLACK, true),
        LINES("Minimalist line pictogram that combines several symbols into one sign: %s." + Style.ALL_PARTS + " Drawn only"
                + " with thick uniform pure white strokes with round ends, very few lines, geometric, perfectly flat, centered,"
                + " large." + Style.ON_BLACK, true),
        /** The words "app icon" would make the model draw rounded corners, which the app adds itself. */
        ILLUSTRATION("Elegant digital illustration of %s. A single large centered subject, simple smooth shapes, soft light,"
                + " few harmonious muted colors. The background is one plain calm color that fills the entire picture right"
                + " into all four corners. No text, no border, no frame.", false);

        /** Without this the model often leaves out the second object. */
        private static final String ALL_PARTS = " Every named object is clearly visible and easy to recognize, separated from"
                + " the others by a thick black gap.";
        private static final String ON_BLACK = " The background is pure black and completely empty. No gray, no gradient,"
                + " no shadow, no text, no frame.";
        private static final Pattern BACKGROUND = Pattern.compile(
                "(?iu)\\s*(,|\\b(on|with|against|in front of|auf|mit|vor)\\b)\\s+((an?|the|einem|dem)\\s+)?([\\w-]+\\s+){0,3}(background|hintergrund)\\b");
        private final String prompt;
        private final boolean symbol;

        Style(String prompt, boolean symbol) {
            this.prompt = prompt;
            this.symbol = symbol;
        }

        /** True if the model only draws a symbol in white on black. The app then adds the colors. */
        public boolean isSymbol() {
            return symbol;
        }

        String prompt(String description, Map<String, String> parts) {
            String colors = parts.isEmpty() ? "" : parts.entrySet().stream()
                    .map(p -> "the " + p.getKey() + " is completely filled with the plain color " + p.getValue())
                    .collect(Collectors.joining(" and ", " Only ", ", everything else is pure white."));
            return prompt.replace("%s", symbol ? sign(description) : description) + colors;
        }

        /** The app draws the background of symbols. A color for it would only leave a gray box. */
        private static String sign(String description) {
            return BACKGROUND.matcher(description).replaceAll("");
        }
    }

    /** What a symbol shows, without its background. */
    String sign() {
        return Style.sign(description);
    }

    public boolean isDraft() {
        return size < FULL;
    }
}
