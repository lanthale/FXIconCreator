package at.itarchitects.fxiconai;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

class ColorWordsTest {

    private static final List<String> KNOWN = List.of("red", "green", "blue", "navy", "purple", "teal", "white", "black", "orange");

    private static List<String> in(String request) {
        return ColorWords.in(request, KNOWN);
    }

    @Test
    void findsGermanAndEnglishColors() {
        assertEquals(List.of("purple"), in("Musikplayer in Lila"));
        assertEquals(List.of("teal"), in("Podcast-App in Türkis"));
        assertEquals(List.of("navy"), in("Banking, dunkelblau"));
        assertEquals(List.of("blue"), in("mach es blauer"));
        assertEquals(List.of("black", "white"), in("a chess game in black and white"));
        assertEquals(List.of("green"), in("ein grünes Blatt"));
        assertEquals(List.of("red"), in("Rotes Icon"));
    }

    @Test
    void ignoresColorsInsideOtherWords() {
        assertEquals(List.of(), in("Brot backen, Fotos, credit card, Greenland-Blaubeeren, protein"));
        assertEquals(List.of(), in("pink")); // not offered by the app here
    }
}
