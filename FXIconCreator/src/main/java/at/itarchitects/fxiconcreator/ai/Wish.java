package at.itarchitects.fxiconcreator.ai;

import at.itarchitects.fxiconcreator.design.ColorNames;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What the user wants to have changed in a symbol. The app sets colors itself. For another sign the model draws the
 * new description, because it loses parts of the picture when it is told to change it.
 *
 * @param background words for {@link ColorNames#background}, if it should change
 * @param symbol words for a color, if the whole symbol should change
 * @param parts objects that get a color of their own, with words for it
 * @param sign what the symbol shows from now on, if that should change
 */
public record Wish(Optional<String> background, Optional<String> symbol, Map<String, String> parts, Optional<String> sign) {

    private static final String TASK = """
            An app icon is a white sign on a colored background. You get what the sign shows and a wish for a change, in any language. Answer with exactly four lines in English and nothing else:
            Background: the new color of the background, as in "dark red" or "blue to green", or one of the words darker, lighter, stronger, calmer. "same" if the wish does not change it.
            Symbol: the new color of the whole sign, or "same".
            Part: one single object of the sign that gets a color of its own, and that color, as in "star: yellow", or "none".
            Sign: what the sign shows after the change, without colors. Keep all objects that the wish does not remove or replace. Describe wishes such as thicker, larger or simpler with words. "same" if the wish is only about colors.
            A color without an object is meant for the background.

            Example sign: a camera with a heart as its lens
            Example wish: mach es grüner
            Background: green
            Symbol: same
            Part: none
            Sign: same

            Example sign: a cloud with a key inside
            Example wish: replace the key with a lock and make the lock orange
            Background: same
            Symbol: same
            Part: lock: orange
            Sign: a cloud with a lock inside

            Example sign: a paper plane in front of a calendar page
            Example wish: das Flugzeug größer und das Symbol hellgelb
            Background: same
            Symbol: light yellow
            Part: none
            Sign: a very large paper plane in front of a small calendar page

            Example sign: a house with a tree next to it
            Example wish: too detailed, and the colors are too loud
            Background: calmer
            Symbol: same
            Part: none
            Sign: a very simple house with a very simple tree next to it, only a few large shapes

            Example sign: a cup with a spoon
            Example wish: noch einen Stern dazu, Hintergrund dunkler
            Background: darker
            Symbol: same
            Part: none
            Sign: a cup with a spoon and a star at the upper right corner""";
    private static final Pattern LINE = Pattern.compile("(?i)(background|symbol|part|sign): *(.+)");
    private static final Pattern PART = Pattern.compile("(?:the )?([\\p{L} -]+?): *([^:,]+)");
    /** The text model likes to add such words to the sign, although the colors have a line of their own. */
    private static final Pattern REMARK = Pattern.compile("(?i),?( (in|with|on|and|using))? ((?!(in|with|on|of)\\b)[\\w-]+ ){0,4}"
            + "(colou?rs?|setting|background|tones?|shades?)( and \\w+ (details|shapes|look))?(?=,|$)");
    private static final Pattern BRIGHTNESS = Pattern.compile("(?i)\\b(bright|dark|vivid|vibrant|lively|colou?rful)(er)? (?=\\p{L})");
    private static final Pattern COLORED = Pattern.compile("(" + ColorNames.PATTERN.pattern() + ") (?=(\\p{L}+))");

    static Wish read(String sign, String wish, Motifs.Writer writer) throws IOException, InterruptedException {
        String answer = writer.write(Motifs.prompt(TASK, "Sign: " + sign, "Wish: " + wish), 150, 0);
        Map<String, String> values = new LinkedHashMap<>();
        for (String line : Motifs.lines(answer)) {
            Matcher m = LINE.matcher(line);
            if (m.matches()) {
                values.putIfAbsent(m.group(1).toLowerCase(Locale.ROOT), m.group(2).strip());
            }
        }
        Map<String, String> parts = new LinkedHashMap<>();
        for (Matcher m = PART.matcher(values.getOrDefault("part", "")); m.find();) {
            if (ColorNames.find(m.group(2)).isPresent()) { // not "pen: thicker"
                parts.put(m.group(1).strip().toLowerCase(Locale.ROOT), m.group(2).strip());
            }
        }
        String shown = REMARK.matcher(values.getOrDefault("sign", "same").replaceAll("\\W+$", "")).replaceAll("");
        Matcher colored = COLORED.matcher(shown);
        while (parts.isEmpty() && colored.find()) {
            if (!sign.toLowerCase(Locale.ROOT).contains(colored.group(1).toLowerCase(Locale.ROOT))) {
                parts.put(colored.group(4).toLowerCase(Locale.ROOT), colored.group(1));
            }
        }
        shown = COLORED.matcher(shown).replaceAll("").replaceAll("(?i)\\b(a)n (?![aeiou])", "$1 ").strip();
        Matcher brightness = BRIGHTNESS.matcher(shown);
        Optional<String> background = value(values, "background");
        if (brightness.find() && !BRIGHTNESS.matcher(sign).find()) {
            background = background.or(() -> Optional.of(brightness.group(1).equalsIgnoreCase("dark") ? "darker" : "stronger"));
            shown = brightness.replaceAll("");
        }
        boolean same = shown.isEmpty() || shown.equalsIgnoreCase("same")
                || plain(shown).equals(plain(COLORED.matcher(sign).replaceAll("")));
        return new Wish(background, value(values, "symbol"), parts, same ? Optional.empty() : Optional.of(shown));
    }

    private static Optional<String> value(Map<String, String> values, String name) {
        return Optional.ofNullable(values.get(name)).filter(v -> !v.toLowerCase(Locale.ROOT).matches("(same|none)\\W*"));
    }

    private static String plain(String text) {
        return text.toLowerCase(Locale.ROOT).replaceAll("\\b(an?|the)\\b|[^\\p{L}\\d]", "");
    }
}
