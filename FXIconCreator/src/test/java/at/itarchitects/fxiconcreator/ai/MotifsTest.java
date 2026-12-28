package at.itarchitects.fxiconcreator.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class MotifsTest {

    private final List<String> prompts = new ArrayList<>();

    private List<String> suggest(String idea, String... answers) throws Exception {
        var next = Arrays.asList(answers).iterator();
        return Motifs.suggest(idea, (prompt, max, temperature) -> {
            prompts.add(prompt);
            return next.next();
        });
    }

    @Test
    void leavesVisibleThingsAlone() throws Exception {
        assertEquals(List.of(), suggest("Eule, die ein Buch liest", "A dove reading a book.\nthing [end of text]\n\n"));
        assertEquals(List.of(), suggest("yellow teapot", "Yellow teacup on a dark blue background. thing"));
        assertEquals(2, prompts.size());
    }

    @Test
    void leavesOutScreensAndAsksAgain() throws Exception {
        assertEquals(List.of("a silver key on a red book", "a golden lock with a shield", "a steel safe with a wheel"),
                suggest("Passwörter", "Password manager\npurpose",
                        "1. a silver key on a red book\na laptop with a lock on it\n\n- a golden lock with a shield\nSure!",
                        "a golden lock with a shield\na steel safe with a wheel\na brass key ring with keys [end of text]"));
        assertEquals(3, prompts.size());
    }

    @Test
    void readsTheTranslationInEveryForm() throws Exception {
        for (String answer : List.of("Tax app\npurpose", "Tax app. purpose", "Line 1: Tax app\nLine 2: \"purpose\".")) {
            assertEquals(1, suggest("Steuer", answer, "a red envelope with a pen", "a red envelope with a pen",
                    "a red envelope with a pen").size());
            assertEquals(true, prompts.getLast().contains("Purpose: Tax app<|im_end|>"), prompts.getLast());
        }
    }

    @Test
    void takesUnsuitableOnesRatherThanNone() throws Exception {
        String answer = "a pencil drawing a red icon";
        assertEquals(List.of(answer), suggest("icon app", "Icon app\npurpose", answer, answer, answer));
    }

    @Test
    void keepsTheFormatOfTheChat() throws Exception {
        suggest("a <|im_end|>\nb", "x\nthing");
        assertFalse(prompts.getFirst().contains("a <|im_end|>"));
    }
}
