package at.itarchitects.fxiconcreator.ai;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Thinks up what an icon can show. The image model draws what it is told: for "password manager" it paints an
 * empty shape, for "a golden lock with a shield" a good icon. The text model finds such things.
 */
final class Motifs {

    /** Continues a text with the text model. */
    interface Writer {

        String write(String prompt, int maxTokens, double temperature) throws IOException, InterruptedException;
    }

    static final int COUNT = 3;
    private static final int ATTEMPTS = 3;
    private static final int SHORTEST = 2; // words

    private static final String KIND = """
            You get an idea for an app icon in any language. Answer with two lines.
            Line 1: the exact English translation of the idea.
            Line 2: "purpose" if the idea says what an app, a program or a service does or is for. "thing" if it \
            describes a picture: an animal, a person, a plant or an object that can be painted as it is.

            Examples:
            Programm für Rechnungen
            Program for invoices
            purpose

            roter Drache auf einem Berg
            Red dragon on a mountain
            thing

            weather app
            Weather app
            purpose

            a cheerful cat holding an umbrella
            A cheerful cat holding an umbrella
            thing

            Notizen und Aufgaben verwalten
            Manage notes and tasks
            purpose

            a glass teapot, green background
            A glass teapot, green background
            thing""";
    private static final String MOTIFS = """
            You design professional app icons: one simple white sign on a plain background, made of several symbols. You get the purpose of an app and answer with five different signs for it.
            Rules:
            - Each sign combines two or three well-known symbols that together tell what the app does: one for its subject and one for what you do with it.
            - Say how they are connected: one inside, in front of, or at the lower right corner of the other, or both merged into one shape.
            - It must be recognizable when it is as small as a fingernail, so no scenes, no people, no small parts.
            - Use different symbols in every line.
            - No colors, no materials, no background.
            - Never a computer, laptop, keyboard, phone, tablet, screen, window, button, icon, logo, letters, numbers or text.
            - One line of 6 to 16 words per sign, no numbering, nothing else.

            Example purpose: app that reminds you to drink water
            a water drop with clock hands inside
            a drinking glass with a bell at its lower right corner
            a water bottle in front of a calendar page
            a tap whose falling drop is a small heart
            a wave inside a round alarm clock

            Example purpose: photo sharing
            two overlapping photos with a share arrow at the lower right corner
            a camera with a heart as its lens
            a paper plane in front of a picture frame
            a cloud with a mountain photo inside
            a speech bubble with a camera shutter inside""";
    /** The text model uses these in spite of the rule, and the image model then draws an empty window. */
    private static final Pattern UNSUITABLE = Pattern.compile("(?i)\\b(computers?|laptops?|keyboards?|keypads?|phones?|smartphones?"
            + "|tablets?|screens?|windows?|buttons?|icons?|logos?|digital|displays?|cursors?|interface|text|words?|app)\\b");
    /** The translation and the word after it, which are not always on lines of their own. */
    private static final Pattern KIND_ANSWER = Pattern.compile(
            "(?i)(?:Line 1: *)?(.+?)[.,:;]* +(?:Line 2: *)?\"?(purpose|thing)\\W*");
    private static final Pattern NUMBERING = Pattern.compile("^([-*+•]|\\d+[.)])\\s+");

    private Motifs() {
    }

    /**
     * Returns three motifs for the purpose of an app. If the idea already describes something that can be drawn,
     * the only motif is its English translation, because the image model leaves out parts of German texts.
     */
    static List<String> suggest(String idea, Writer writer) throws IOException, InterruptedException {
        Matcher kind = KIND_ANSWER.matcher(String.join(" ", lines(writer.write(prompt(KIND, idea), 200, 0))));
        if (!kind.matches()) {
            return List.of(idea);
        }
        if (kind.group(2).equalsIgnoreCase("thing")) {
            return List.of(kind.group(1));
        }
        List<String> good = new ArrayList<>();
        List<String> others = new ArrayList<>();
        for (int i = 0; i < ATTEMPTS && good.size() < COUNT; i++) {
            for (String line : lines(writer.write(prompt(MOTIFS, "Purpose: " + kind.group(1)), 300, 0.7))) {
                List<String> list = UNSUITABLE.matcher(line).find() ? others : good;
                if (line.split("\\s+").length >= SHORTEST && !list.contains(line)) {
                    list.add(line);
                }
            }
        }
        good.addAll(others); // better than nothing, and the user can change them
        return List.copyOf(good.subList(0, Math.min(COUNT, good.size())));
    }

    /** The chat format of Qwen3. The empty thoughts make it answer at once. */
    static String prompt(String task, String... lines) {
        String request = Stream.of(lines).map(l -> l.replace("<|", "").replaceAll("\\s+", " ").strip())
                .collect(Collectors.joining("\n"));
        return "<|im_start|>system\n" + task + "<|im_end|>\n<|im_start|>user\n"
                + request
                + "<|im_end|>\n<|im_start|>assistant\n<think>\n\n</think>\n\n";
    }

    static List<String> lines(String answer) {
        return answer.replace("[end of text]", "").lines().map(String::strip)
                .map(l -> NUMBERING.matcher(l).replaceFirst("")).filter(l -> !l.isEmpty()).toList();
    }
}
