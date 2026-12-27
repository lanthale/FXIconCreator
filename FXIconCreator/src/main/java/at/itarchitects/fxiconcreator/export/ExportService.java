package at.itarchitects.fxiconcreator.export;

import at.itarchitects.fxiconcreator.design.IconDesign;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Set;
import java.util.function.DoubleConsumer;

/** Writes a design for the chosen platforms, each into its own folder. Do not call on the FX thread. */
public final class ExportService {

    public enum Platform {
        WINDOWS("win"), MACOS("osx"), LINUX("linux"), ANDROID("android"), IOS("ios");

        private final String folder;

        Platform(String folder) {
            this.folder = folder;
        }

        public String folder() {
            return folder;
        }
    }

    private ExportService() {
    }

    public static void export(IconDesign design, AppIdentity app, Set<Platform> platforms, Path directory,
            DoubleConsumer progress) throws IOException {
        IconSource source = new IconSource(design);
        int done = 0;
        for (Platform platform : platforms) {
            Path target = directory.resolve(platform.folder());
            switch (platform) {
                case WINDOWS -> WindowsExporter.export(source, target);
                case MACOS -> AppleExporter.exportMac(source, target);
                case LINUX -> LinuxExporter.export(source, app, target);
                case ANDROID -> PngCodec.write(source.at(512), target.resolve("icon.png"));
                case IOS -> AppleExporter.exportIos(source, target);
            }
            progress.accept((double) ++done / platforms.size());
        }
    }
}
