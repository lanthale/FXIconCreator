package at.itarchitects.fxiconcreator.export;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import at.itarchitects.fxiconcreator.FxToolkit;
import at.itarchitects.fxiconcreator.design.IconDesign;
import at.itarchitects.fxiconcreator.design.IconDesign.Background;
import at.itarchitects.fxiconcreator.design.IconDesign.BackgroundShape;
import at.itarchitects.fxiconcreator.design.IconDesign.Glyph;
import at.itarchitects.fxiconcreator.design.IconDesign.Placement;
import at.itarchitects.fxiconcreator.design.PixelImage;
import at.itarchitects.fxiconcreator.export.ExportService.Platform;
import java.io.ByteArrayInputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.List;
import javafx.scene.image.Image;
import javafx.scene.paint.Color;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ExportTest {

    private static final AppIdentity APP = new AppIdentity("Rocket & Co", "org.example.Rocket");
    private static final IconDesign DESIGN = new IconDesign(
            new Background(BackgroundShape.ROUNDED, Color.ORANGE, Color.RED, 90),
            List.of(new Glyph("mdi2r-rocket", Color.WHITE, Placement.CENTER)));

    @BeforeAll
    static void startToolkit() throws InterruptedException {
        FxToolkit.start();
    }

    @Test
    void writesAllPlatforms(@TempDir Path temp) throws Exception {
        // -Dexport.keep=<dir> keeps the result for checks with iconutil, actool and sips.
        Path dir = System.getProperty("export.keep") == null ? temp : Path.of(System.getProperty("export.keep"));
        ExportService.export(DESIGN, APP, EnumSet.allOf(Platform.class), dir, p -> { });

        ByteBuffer ico = ByteBuffer.wrap(Files.readAllBytes(dir.resolve("win/icon.ico"))).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(1, ico.getShort(2));
        assertEquals(WindowsExporter.SIZES.size(), ico.getShort(4));
        int end = 6 + 16 * WindowsExporter.SIZES.size();
        for (int i = 0; i < WindowsExporter.SIZES.size(); i++) {
            int entry = 6 + 16 * i;
            assertEquals(WindowsExporter.SIZES.get(i) & 255, ico.get(entry) & 255);
            assertEquals(end, ico.getInt(entry + 12));
            end += ico.getInt(entry + 8);
        }
        assertEquals(ico.capacity(), end);

        Path assets = dir.resolve("win/msix/Assets");
        assertPng(assets.resolve("AppList.targetsize-24_altform-unplated.png"), 24);
        assertPng(assets.resolve("AppList.scale-200.png"), 88);
        assertPng(assets.resolve("StoreLogo.scale-125.png"), 63);
        assertPng(assets.resolve("MedTile.scale-400.png"), 600);

        assertPng(dir.resolve("osx/AppIcon.appiconset/mac-512@2x.png"), 1024);
        Image mac = new Image(dir.resolve("osx/AppIcon.appiconset/mac-512@2x.png").toUri().toString());
        assertEquals(0, mac.getPixelReader().getArgb(98, 512) >>> 24);
        assertEquals(255, mac.getPixelReader().getArgb(102, 512) >>> 24);
        Image windows = new Image(dir.resolve("win/msix/Assets/AppList.targetsize-256.png").toUri().toString());
        assertEquals(255, windows.getPixelReader().getArgb(1, 128) >>> 24);
        for (String name : List.of("light", "dark", "tinted")) {
            assertPng(dir.resolve("ios/AppIcon.appiconset/ios-" + name + ".png"), 1024);
        }
        // PNG color type 2 = RGB without alpha, as the App Store requires.
        assertEquals(2, Files.readAllBytes(dir.resolve("ios/AppIcon.appiconset/ios-light.png"))[25]);

        Path hicolor = dir.resolve("linux/share/icons/hicolor");
        assertPng(hicolor.resolve("48x48/apps/org.example.Rocket.png"), 48);
        assertTrue(Files.exists(hicolor.resolve("scalable/apps/org.example.Rocket.svg")));
        assertTrue(Files.exists(hicolor.resolve("symbolic/apps/org.example.Rocket-symbolic.svg")));
        assertTrue(Files.readString(dir.resolve("linux/share/metainfo/org.example.Rocket.metainfo.xml"))
                .contains("Rocket &amp; Co"));
        assertPng(dir.resolve("android/icon.png"), 512);
    }

    private static void assertPng(Path file, int size) throws Exception {
        Image image = new Image(new ByteArrayInputStream(Files.readAllBytes(file)));
        assertFalse(image.isError(), file.toString());
        assertEquals(size, image.getWidth(), file.toString());
        assertEquals(size, image.getHeight(), file.toString());
    }

    @Test
    void macMarginIsOnlyAddedWhereItIsMissing() {
        assertEquals(824 / 1024.0, AppleExporter.macScale(square(0, 1024)));
        assertEquals(1, AppleExporter.macScale(square(100, 924)));
        assertEquals(1, AppleExporter.macScale(square(300, 700)));
        assertEquals(824 / 1024.0, AppleExporter.macScale(square(0, 500))); // off center, touches the edge
        assertEquals(1, AppleExporter.macScale(new PixelImage(1024, new int[1024 * 1024])));
    }

    private static PixelImage square(int from, int to) {
        int[] argb = new int[1024 * 1024];
        java.util.Arrays.fill(argb, 0x40000000); // a soft shadow does not count
        for (int y = from; y < to; y++) {
            java.util.Arrays.fill(argb, y * 1024 + from, y * 1024 + to, 0xFFFF0000);
        }
        return new PixelImage(1024, argb);
    }

    @Test
    void pngKeepsColorAndAlpha() {
        int[] pixels = {0xFF102030, 0x80FF0000, 0x00000000, 0xFFFFFFFF};
        Image image = new Image(new ByteArrayInputStream(PngCodec.encode(new PixelImage(2, pixels))));
        for (int i = 0; i < 4; i++) {
            assertEquals(pixels[i], image.getPixelReader().getArgb(i % 2, i / 2));
        }
    }

    @Test
    void icoStoresSmallImagesBottomUpWithMask() {
        byte[] ico = IcoWriter.encode(List.of(new PixelImage(2, new int[]{0xFF010203, 0, 0xFF040506, 0xFF070809})));
        int bitmap = 22;
        assertArrayEquals(new byte[]{6, 5, 4, -1, 9, 8, 7, -1, 3, 2, 1, -1, 0, 0, 0, 0},
                java.util.Arrays.copyOfRange(ico, bitmap + 40, bitmap + 56));
        assertEquals(0, ico[bitmap + 56]); // lower row: opaque
        assertEquals(0x40, ico[bitmap + 60]); // upper row: second pixel transparent
    }

    @Test
    void runLengthEncodingSurvivesARoundTrip() {
        byte[] data = new byte[1000];
        for (int i = 0; i < data.length; i++) {
            data[i] = (byte) (i % 300 < 200 ? 7 : i * 31);
        }
        ByteBuffer in = ByteBuffer.wrap(IcnsWriter.runLengthEncode(data));
        ByteBuffer out = ByteBuffer.allocate(data.length);
        while (in.hasRemaining()) {
            int control = in.get() & 255;
            if (control < 128) {
                for (int i = 0; i <= control; i++) {
                    out.put(in.get());
                }
            } else {
                byte value = in.get();
                for (int i = 0; i < control - 125; i++) {
                    out.put(value);
                }
            }
        }
        assertArrayEquals(data, out.array());
    }

    @Test
    void checksAppIds() {
        assertTrue(AppIdentity.isValidId("org.example.app"));
        assertTrue(AppIdentity.isValidId("io.github.user.My-App"));
        for (String bad : List.of("", "app", "org.example", "org..app", "1org.example.app", "org.example.a b", "../a.b.c")) {
            assertFalse(AppIdentity.isValidId(bad), bad);
        }
        assertThrows(IllegalArgumentException.class, () -> new AppIdentity(" ", "org.example.app"));
    }
}
