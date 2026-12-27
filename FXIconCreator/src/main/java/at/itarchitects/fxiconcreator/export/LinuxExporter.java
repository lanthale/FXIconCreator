package at.itarchitects.fxiconcreator.export;

import at.itarchitects.fxiconcreator.design.DesignRenderer;
import at.itarchitects.fxiconcreator.design.IconDesign;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import javafx.scene.paint.Color;

/** The hicolor theme layout of the freedesktop.org icon theme specification, as used by Flatpak and distributions. */
final class LinuxExporter {

    static final List<Integer> SIZES = List.of(16, 22, 24, 32, 48, 64, 128, 256, 512);
    /** The default color of symbolic icons; desktops replace it with the text color. */
    private static final Color SYMBOLIC = Color.web("#2e3436");

    private LinuxExporter() {
    }

    static void export(IconSource source, AppIdentity app, Path directory) throws IOException {
        IconDesign design = source.design();
        Path share = directory.resolve("share");
        Path hicolor = share.resolve("icons/hicolor");
        PngCodec.write(source.at(512), directory.resolve("icon.png"));
        for (int size : SIZES) {
            PngCodec.write(source.at(size), hicolor.resolve(size + "x" + size + "/apps/" + app.id() + ".png"));
        }
        if (design.isVector()) {
            Path scalable = Files.createDirectories(hicolor.resolve("scalable/apps"));
            DesignRenderer.writeSvg(design, 512, scalable.resolve(app.id() + ".svg"));
        }
        if (design.isRecolorable()) {
            Path symbolic = Files.createDirectories(hicolor.resolve("symbolic/apps"));
            DesignRenderer.writeSvg(design.withoutBackground().monochrome(SYMBOLIC), 16,
                    symbolic.resolve(app.id() + "-symbolic.svg"));
        }

        Files.writeString(Files.createDirectories(share.resolve("applications")).resolve(app.id() + ".desktop"), """
                [Desktop Entry]
                Type=Application
                Name=%s
                # Replace with your executable and a category from the desktop menu specification
                Exec=%s
                Icon=%s
                Categories=Utility;
                Terminal=false
                """.formatted(app.name().replace("\\", "\\\\"), lastPart(app.id()), app.id()));
        Files.writeString(Files.createDirectories(share.resolve("metainfo")).resolve(app.id() + ".metainfo.xml"), """
                <?xml version="1.0" encoding="UTF-8"?>
                <!-- Template: replace the texts in capitals, then check with "appstreamcli validate". -->
                <component type="desktop-application">
                  <id>%1$s</id>
                  <name>%2$s</name>
                  <summary>ONE LINE ABOUT THE APP</summary>
                  <metadata_license>CC0-1.0</metadata_license>
                  <project_license>SPDX LICENSE ID</project_license>
                  <description>
                    <p>WHAT THE APP DOES</p>
                  </description>
                  <launchable type="desktop-id">%1$s.desktop</launchable>
                </component>
                """.formatted(app.id(), escapeXml(app.name())));
    }

    private static String lastPart(String id) {
        return id.substring(id.lastIndexOf('.') + 1);
    }

    private static String escapeXml(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
