package at.itarchitects.fxiconcreator.design;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import at.itarchitects.fxiconcreator.FxToolkit;
import java.util.HashSet;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class IkonCatalogTest {

    @BeforeAll
    static void startToolkit() throws InterruptedException {
        FxToolkit.start();
    }

    @Test
    void everyPackHasDrawableIcons() {
        IkonCatalog catalog = IkonCatalog.get();
        System.out.println(catalog.packs().size() + " packs, " + catalog.size() + " icons");
        assertTrue(catalog.size() > 10_000);
        for (String pack : catalog.packs()) {
            IkonCatalog.Entry first = catalog.entries(pack).get(0);
            assertDoesNotThrow(() -> DesignRenderer.onFxThread(() -> GlyphOutlines.outline(first.literal())),
                    pack + ": " + first.literal());
        }
    }

    @Test
    void leavesOutEmptyGlyphs() {
        assertTrue(IkonCatalog.get().entries("FluentUiFilledMZ").stream().noneMatch(e -> e.literal().equals("fltfmz-music-20")));
        assertTrue(IkonCatalog.get().search(List.of("music"), 200).stream().noneMatch(e -> e.literal().equals("fltfmz-music-20")));
    }

    @Test
    void findsObviousSymbolsFirst() {
        for (String word : List.of("rocket", "camera", "lock", "music", "heart", "leaf")) {
            List<IkonCatalog.Entry> hits = IkonCatalog.get().search(List.of(word), 12);
            assertTrue(hits.get(0).words().contains(word), word + " -> " + hits.get(0));
            assertEquals(hits.size(), new HashSet<>(hits.stream().map(IkonCatalog.Entry::label).toList()).size());
        }
        assertTrue(IkonCatalog.get().search(List.of("qzxv"), 5).isEmpty());
    }
}
