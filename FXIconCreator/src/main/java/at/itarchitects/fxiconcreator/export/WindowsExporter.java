package at.itarchitects.fxiconcreator.export;

import at.itarchitects.fxiconcreator.design.PixelImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Sizes and file names follow
 * <a href="https://learn.microsoft.com/windows/apps/design/iconography/app-icon-construction">Microsoft's
 * guide to app icon construction</a>.
 */
final class WindowsExporter {

    static final List<Integer> SIZES = List.of(16, 20, 24, 30, 32, 36, 40, 48, 60, 64, 72, 80, 96, 256);
    private static final List<Integer> SCALES = List.of(100, 125, 150, 200, 400);
    /** Without the unplated files Windows puts a colored plate behind the icon. */
    private static final List<String> VARIANTS = List.of("", "_altform-unplated", "_altform-lightunplated");

    private WindowsExporter() {
    }

    static void export(IconSource source, Path directory) throws IOException {
        Files.createDirectories(directory);
        List<PixelImage> images = new ArrayList<>();
        for (int size : SIZES) {
            images.add(source.at(size));
        }
        Files.write(directory.resolve("icon.ico"), IcoWriter.encode(images));

        Path msix = directory.resolve("msix");
        Path assets = msix.resolve("Assets");
        for (int size : SIZES) {
            for (String variant : VARIANTS) {
                PngCodec.write(source.at(size), assets.resolve("AppList.targetsize-" + size + variant + ".png"));
            }
        }
        for (int scale : SCALES) {
            String suffix = ".scale-" + scale + ".png";
            PngCodec.write(source.at(scaled(44, scale)), assets.resolve("AppList" + suffix));
            PngCodec.write(source.at(scaled(50, scale)), assets.resolve("StoreLogo" + suffix));
            int tile = scaled(150, scale);
            PngCodec.write(source.at(tile / 2).centeredOn(tile), assets.resolve("MedTile" + suffix));
        }
        Files.writeString(msix.resolve("AppxManifest-snippet.xml"), """
                <!-- Merge these entries into Package.appxmanifest and copy the Assets folder next to it. -->
                <Properties>
                  <Logo>Assets\\StoreLogo.png</Logo>
                </Properties>

                <uap:VisualElements
                    BackgroundColor="transparent"
                    Square44x44Logo="Assets\\AppList.png"
                    Square150x150Logo="Assets\\MedTile.png" />
                """);
    }

    private static int scaled(int base, int scale) {
        return (int) Math.round(base * scale / 100.0);
    }
}
