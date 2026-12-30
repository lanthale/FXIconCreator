package at.itarchitects.fxiconcreator.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** The answers are those that the text model gave. */
class WishTest {

    private static final String SIGN = "a notebook with a fountain pen in front of it";

    private static Wish read(String background, String symbol, String part, String sign) throws Exception {
        return Wish.read(SIGN, "wish", (prompt, max, temperature) -> {
            assertTrue(prompt.contains("Sign: " + SIGN + "\nWish: wish<|im_end|>"), prompt);
            return "Background: " + background + " \nSymbol: " + symbol + " \nPart: " + part + " \nSign: " + sign + " [end of text]\n\n";
        });
    }

    @Test
    void colorsAloneNeedNoNewDrawing() throws Exception {
        for (String sign : new String[] {"same", SIGN, SIGN + " in a darker setting", SIGN + ", with bold and vivid colors",
            SIGN + ", with softer colors and simpler details", SIGN + ", with brighter colors and clearer details.",
            SIGN + ", using bold and vivid colors", "a dark notebook with a fountain pen in front of it"}) {
            Wish wish = read("darker", "same", "none", sign);
            assertEquals(new Wish(Optional.of("darker"), Optional.empty(), Map.of(), Optional.empty()), wish, sign);
        }
        assertEquals(new Wish(Optional.of("stronger"), Optional.empty(), Map.of(), Optional.empty()),
                read("same", "same", "none", "a vibrant notebook with a lively fountain pen in front of it"));
        assertEquals(Optional.of("light yellow"), read("same", "light yellow", "none", "same").symbol());
    }

    @Test
    void newSignsHaveNoColors() throws Exception {
        assertEquals(new Wish(Optional.empty(), Optional.empty(), Map.of(), Optional.of("a notebook with a feather in front of it")),
                read("same", "same", "pen: thicker", "a notebook with a feather in front of it"));
        Wish star = read("same", "same", "none", SIGN + " and a small red star at the upper right corner");
        assertEquals(Map.of("star", "red"), star.parts());
        assertEquals(Optional.of(SIGN + " and a small star at the upper right corner"), star.sign());
    }

    @Test
    void partsGetColors() throws Exception {
        assertEquals(new Wish(Optional.empty(), Optional.empty(), Map.of("pen", "gold"), Optional.empty()),
                read("same", "same", "pen: gold", "a notebook with a gold fountain pen in front of it"));
        assertEquals(Map.of("star", "dark red", "pen", "blue"), read("same", "same", "star: dark red, pen: blue", "same").parts());
    }

    @Test
    void nonsenseChangesNothing() throws Exception {
        assertEquals(new Wish(Optional.empty(), Optional.empty(), Map.of(), Optional.empty()),
                Wish.read(SIGN, "?", (prompt, max, temperature) -> "Sorry"));
    }
}
