package at.itarchitects.fxiconcreator.design;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import at.itarchitects.fxiconcreator.FxToolkit;
import at.itarchitects.fxiconcreator.design.IconDesign.Background;
import at.itarchitects.fxiconcreator.design.IconDesign.BackgroundShape;
import at.itarchitects.fxiconcreator.design.IconDesign.Bitmap;
import at.itarchitects.fxiconcreator.design.IconDesign.Glyph;
import at.itarchitects.fxiconcreator.design.IconDesign.Placement;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import javafx.scene.image.Image;
import javafx.scene.image.WritableImage;
import javafx.scene.paint.Color;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DesignRendererTest {

    private static final IconDesign ROCKET = new IconDesign(
            new Background(BackgroundShape.ROUNDED, Color.BLUE, Color.NAVY, 90),
            List.of(new Glyph("mdi2r-rocket", Color.WHITE, Placement.CENTER)));

    @BeforeAll
    static void startToolkit() throws InterruptedException {
        FxToolkit.start();
    }

    private static int pixel(PixelImage image, double x, double y) {
        int s = image.size();
        return image.argb()[(int) (y * s) * s + (int) (x * s)];
    }

    @Test
    void drawsBackgroundCornersAndSymbolInEverySize() {
        for (int size : List.of(16, 48, 256, 1024)) {
            PixelImage image = DesignRenderer.render(ROCKET, size);
            assertEquals(size, image.size());
            assertEquals(0, pixel(image, 0, 0) >>> 24, "corner must be transparent at " + size);
            assertEquals(255, pixel(image, 0.5, 0.1) >>> 24, "background must be opaque at " + size);
            boolean white = false;
            for (int p : image.argb()) {
                white |= (p & 0xFFFFFF) > 0xF0F0F0 && p >>> 24 == 255;
            }
            assertTrue(white, "symbol missing at " + size);
        }
    }

    @Test
    void symbolIsCenteredAndHasTheRequestedSize() {
        IconDesign design = IconDesign.ofGlyph("mdi2s-square", Color.RED, null);
        PixelImage image = DesignRenderer.render(design, 1000);
        int min = 1000;
        int max = 0;
        for (int i = 0; i < image.argb().length; i++) {
            if (image.argb()[i] >>> 24 > 128) {
                min = Math.min(min, i % 1000);
                max = Math.max(max, i % 1000);
            }
        }
        assertEquals(50, min, 2);
        assertEquals(949, max, 2);
    }

    @Test
    void writtenSvgLooksLikeTheDesign(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("icon.svg");
        DesignRenderer.writeSvg(ROCKET, 512, file);
        String svg = Files.readString(file);
        assertFalse(svg.contains("<text"), "glyphs must be outlines, not text");
        IconImport.Result again = IconImport.load(file);
        PixelImage expected = DesignRenderer.render(ROCKET, 128);
        PixelImage actual = DesignRenderer.render(again.design(), 128);
        long different = 0;
        for (int i = 0; i < expected.argb().length; i++) {
            int a = expected.argb()[i];
            int b = actual.argb()[i];
            int distance = 0;
            for (int shift = 0; shift < 32; shift += 8) {
                distance = Math.max(distance, Math.abs((a >> shift & 255) - (b >> shift & 255)));
            }
            different += distance > 48 ? 1 : 0;
        }
        assertTrue(different < expected.argb().length * 0.03, different + " pixels differ");
    }

    @Test
    void importedSvgKeepsItsMargins(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("in.svg");
        // Half of the view box is empty, and its origin is not 0/0.
        Files.writeString(file, """
                <?xml version="1.0"?>
                <svg width="48px" height="48px" viewBox="10 10 20 20" xmlns="http://www.w3.org/2000/svg">
                  <rect x="20" y="10" width="10" height="20" fill="#ff0000"/>
                </svg>
                """);
        IconDesign design = IconImport.load(file).design();
        Path again = dir.resolve("out.svg");
        DesignRenderer.writeSvg(design, 256, again);
        for (IconDesign d : List.of(design, IconImport.load(again).design())) {
            PixelImage image = DesignRenderer.render(d, 100);
            assertEquals(0, pixel(image, 0.25, 0.5) >>> 24);
            assertEquals(0xFFFF0000, pixel(image, 0.75, 0.5));
            assertEquals(0xFFFF0000, pixel(image, 0.95, 0.95));
        }
    }

    @Test
    void reportsBrokenSvg(@TempDir Path dir) throws IOException {
        for (String bad : List.of("", "<html/>", "<svg/>", "<svg><g></svg>", "<svg viewBox='0 0 1 1'></svg>")) {
            Path file = dir.resolve("bad.svg");
            Files.writeString(file, bad);
            assertThrows(IconImport.ImportException.class, () -> IconImport.load(file), bad);
        }
    }

    @Test
    void refusesSvgForBitmaps(@TempDir Path dir) {
        Image image = DesignRenderer.renderImage(ROCKET, 512);
        IconDesign bitmap = new IconDesign(Background.NONE, List.of(new Bitmap(image, Placement.FULL)));
        assertFalse(bitmap.isVector());
        assertThrows(IOException.class, () -> DesignRenderer.writeSvg(bitmap, 512, dir.resolve("x.svg")));
    }

    @Test
    void scaledBitmapKeepsFineDetails() {
        // A 1 px checkerboard has to become an even gray, not one of its two colors.
        WritableImage board = new WritableImage(1024, 1024);
        for (int y = 0; y < 1024; y++) {
            for (int x = 0; x < 1024; x++) {
                board.getPixelWriter().setColor(x, y, (x + y) % 2 == 0 ? Color.BLACK : Color.WHITE);
            }
        }
        PixelImage small = DesignRenderer.render(IconDesign.ofImage(board), 16);
        for (int p : small.argb()) {
            assertEquals(128, p & 255, 12);
        }
    }

    @Test
    void pictureIsCutToTheShape() {
        IconDesign design = IconDesign.ofPicture(DesignRenderer.renderImage(IconDesign.ofGlyph("mdi2r-rocket",
                Color.WHITE, Color.PURPLE), 512), BackgroundShape.ROUNDED);
        for (int size : List.of(32, 1024)) {
            PixelImage image = DesignRenderer.render(design, size);
            assertEquals(0, pixel(image, 0, 0) >>> 24);
            assertEquals(255, pixel(image, 0.5, 0.05) >>> 24);
        }
        PixelImage square = DesignRenderer.render(design.withBackground(
                design.background().withShape(BackgroundShape.SQUARE)), 1024);
        assertEquals(255, pixel(square, 0, 0) >>> 24); // iOS rounds the corners itself
    }

    @Test
    void symbolGetsTheColorsAndTheMarginOfTheApp() {
        // A small symbol in a corner, on a black that is not quite pure.
        WritableImage drawing = new WritableImage(200, 200);
        for (int i = 0; i < 200 * 200; i++) {
            boolean symbol = i % 200 >= 10 && i % 200 < 60 && i / 200 >= 120 && i / 200 < 170;
            drawing.getPixelWriter().setArgb(i % 200, i / 200, symbol ? 0xFFFAFAFA : 0xFF080808);
        }
        Background background = Palette.TEAL.background(BackgroundShape.ROUNDED);
        PixelImage image = DesignRenderer.render(IconDesign.ofSymbol(drawing, background, null, List.of()), 1000);
        PixelImage empty = DesignRenderer.render(new IconDesign(background, List.of()), 1000);
        assertEquals(0xFFFFFFFF, pixel(image, 0.5, 0.5));
        assertEquals(0xFFFFFFFF, pixel(image, 0.22, 0.5));
        assertEquals(0xFFFFFFFF, pixel(image, 0.5, 0.78));
        assertEquals(pixel(empty, 0.17, 0.5), pixel(image, 0.17, 0.5)); // black has disappeared
        assertEquals(0, pixel(image, 0, 0) >>> 24);

        IconDesign black = IconDesign.ofSymbol(new WritableImage(64, 64), background, null, List.of());
        assertEquals(pixel(empty, 0.5, 0.5), pixel(DesignRenderer.render(black, 1000), 0.5, 0.5));
    }

    @Test
    void symbolsGetTheColorsOfTheUser() {
        WritableImage drawing = new WritableImage(100, 100);
        for (int y = 0; y < 100; y++) {
            for (int x = 0; x < 100; x++) {
                drawing.getPixelWriter().setColor(x, y, x < 50 ? Color.WHITE : Color.web("#b8ad68")); // a dull yellow
            }
        }
        Color yellow = Color.web("#efc84a");
        Background white = ColorNames.background(Palette.BLUE.background(BackgroundShape.SQUARE), "white").orElseThrow();
        PixelImage image = DesignRenderer.render(IconDesign.ofSymbol(drawing, white, null, List.of(yellow, Color.RED)), 1000);
        assertEquals(0xFF24262C, pixel(image, 0.3, 0.5)); // white would be invisible
        assertEquals(0xFFEFC84A, pixel(image, 0.7, 0.5));
        image = DesignRenderer.render(IconDesign.ofSymbol(drawing, white, Color.RED, List.of()), 1000);
        assertEquals(0xFFFF0000, pixel(image, 0.3, 0.5));
    }

    @Test
    void understandsColors() {
        Background blue = Palette.BLUE.background(BackgroundShape.CIRCLE);
        Background red = ColorNames.background(blue, "Dark red").orElseThrow();
        assertEquals(BackgroundShape.CIRCLE, red.shape());
        assertTrue(red.start().getRed() > 2 * red.start().getBlue() && red.start().getBrightness() < 0.6);
        assertTrue(ColorNames.background(blue, "darker").orElseThrow().start().getBrightness() < blue.start().getBrightness());
        Background gradient = ColorNames.background(blue, "blue to green").orElseThrow();
        assertTrue(gradient.start().getBlue() > gradient.start().getGreen());
        assertTrue(gradient.end().getGreen() > gradient.end().getBlue());
        assertEquals(Color.SALMON, ColorNames.find("salmon").orElseThrow());
        assertEquals(Color.web("#123456"), ColorNames.find("#123456").orElseThrow());
        assertTrue(ColorNames.find("thicker").isEmpty());
        assertTrue(ColorNames.find("").isEmpty());
    }

    @Test
    void whiteIsReadableOnEveryPalette() {
        for (Palette palette : Palette.values()) {
            Background b = palette.background(BackgroundShape.SQUARE);
            assertTrue(IconDesign.contrast(Color.WHITE, b.start()) > 2.8, palette.name());
            assertTrue(IconDesign.contrast(Color.WHITE, b.end()) > 4.5, palette.name());
        }
    }
}
