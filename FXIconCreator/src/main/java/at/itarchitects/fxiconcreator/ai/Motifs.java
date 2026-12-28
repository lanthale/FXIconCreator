package at.itarchitects.fxiconcreator.ai;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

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
    private static final int SHORTEST = 4; // words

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
            You turn the purpose of an app into five different pictures that an illustrator can draw as its icon.
            Rules:
            - Each picture shows one main object that stands for the purpose, and at most one more object that touches \
            or overlaps it. If the purpose has two halves, combine them.
            - Use well-known everyday objects, tools, animals or characters. Name material and color.
            - Never a computer, laptop, keyboard, phone, tablet, screen, window, button, icon, logo, letters or text.
            - End each one with a plain background color that contrasts with the object.
            - One line of 10 to 25 words per picture, no numbering, nothing else.

            Example purpose: app that reminds you to drink water
            a clear glass of blue water with a golden alarm bell leaning against it, mint green background
            a smiling blue water drop holding a small red alarm clock, pale yellow background
            a turquoise water bottle with a round white clock face on its front, coral background
            a silver tap with one big blue drop falling into a brass bell, cream background
            a blue whale wearing a red wrist watch around its tail, light orange background""";
    /** The text model uses these in spite of the rule, and the image model then draws an empty window. */
    private static final Pattern UNSUITABLE = Pattern.compile("(?i)\\b(computers?|laptops?|keyboards?|keypads?|phones?|smartphones?"
            + "|tablets?|screens?|windows?|buttons?|icons?|logos?|digital|displays?|cursors?|interface|text|app)\\b");
    /** The translation and the word after it, which are not always on lines of their own. */
    private static final Pattern PURPOSE = Pattern.compile("(?i)(?:Line 1: *)?(.+?)[.,:;]* +(?:Line 2: *)?\"?purpose\\W*");
    private static final Pattern NUMBERING = Pattern.compile("^([-*+•]|\\d+[.)])\\s+");

    private Motifs() {
    }

    /** Returns three motifs, or none if the idea already describes something that can be drawn as it is. */
    static List<String> suggest(String idea, Writer writer) throws IOException, InterruptedException {
        Matcher purpose = PURPOSE.matcher(String.join(" ", lines(writer.write(prompt(KIND, idea), 200, 0))));
        if (!purpose.matches()) {
            return List.of();
        }
        List<String> good = new ArrayList<>();
        List<String> others = new ArrayList<>();
        for (int i = 0; i < ATTEMPTS && good.size() < COUNT; i++) {
            for (String line : lines(writer.write(prompt(MOTIFS, "Purpose: " + purpose.group(1)), 300, 0.7))) {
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
    private static String prompt(String task, String idea) {
        return "<|im_start|>system\n" + task + "<|im_end|>\n<|im_start|>user\n"
                + idea.replace("<|", "").replaceAll("\\s+", " ").strip()
                + "<|im_end|>\n<|im_start|>assistant\n<think>\n\n</think>\n\n";
    }

    private static List<String> lines(String answer) {
        return answer.replace("[end of text]", "").lines().map(String::strip)
                .map(l -> NUMBERING.matcher(l).replaceFirst("")).filter(l -> !l.isEmpty()).toList();
    }
}
