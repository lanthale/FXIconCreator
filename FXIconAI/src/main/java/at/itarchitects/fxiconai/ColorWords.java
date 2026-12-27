package at.itarchitects.fxiconai;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Recognizes colors that are named in a request. The small models follow English color names well but
 * mix up German ones ("Lila" became orange or lime), so named colors are not left to the model.
 */
final class ColorWords {

    /** Longer words first where one contains the other; German words match with their endings (blaues, blauer). */
    private static final Map<String, String> WORDS = new LinkedHashMap<>();

    static {
        add("navy", "dunkelblau", "nachtblau", "marineblau", "navy blue", "dark blue", "navy");
        add("cyan", "hellblau", "himmelblau", "light blue", "sky blue", "cyan");
        add("teal", "türkis", "tuerkis", "petrol", "turquoise", "teal");
        add("lime", "hellgrün", "hellgruen", "limette", "light green", "lime");
        add("green", "grün", "gruen", "green");
        add("indigo", "indigo");
        add("blue", "blau", "blue");
        add("purple", "violett", "lila", "purple", "violet");
        add("pink", "rosarot", "rosa", "pink", "magenta");
        add("amber", "bernstein", "amber", "gold");
        add("orange", "orange");
        add("yellow", "gelb", "yellow");
        add("brown", "braun", "brown");
        add("beige", "beige", "creme");
        add("red", "rot", "rote", "roter", "rotes", "roten", "rotem", "red");
        add("gray", "grau", "grey", "gray", "silber", "silver");
        add("black", "schwarz", "black");
        add("white", "weiß", "weiss", "white");
    }

    private static final Pattern PATTERN = Pattern.compile("(?<!\\p{L})(" + String.join("|", WORDS.keySet())
            + ")(?:e|er|es|en|em|ere|eres|eren|erer|ish|lich|liche|licher|liches|ton|tönen|töne)?(?!\\p{L})");

    private ColorWords() {
    }

    private static void add(String color, String... words) {
        for (String word : words) {
            WORDS.put(word, color);
        }
    }

    /** The named colors in order of appearance, limited to those the app knows. */
    static List<String> in(String request, List<String> known) {
        List<String> found = new ArrayList<>();
        Matcher matcher = PATTERN.matcher(request.toLowerCase(Locale.ROOT));
        while (matcher.find()) {
            String color = WORDS.get(matcher.group(1));
            if (known.contains(color) && !found.contains(color)) {
                found.add(color);
            }
        }
        return found;
    }
}
