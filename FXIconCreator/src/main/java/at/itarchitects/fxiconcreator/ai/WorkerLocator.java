package at.itarchitects.fxiconcreator.ai;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Finds the worker and the Java runtime that jpackage puts next to the app, or those of a build tree. */
final class WorkerLocator {

    private static final String MAIN = "at.itarchitects.fxiconai.Worker";

    private WorkerLocator() {
    }

    static Optional<List<String>> command(Path models) {
        List<Path[]> candidates = new ArrayList<>(); // folder with the jars, Java home
        ProcessHandle.current().info().command().map(Path::of).map(Path::getParent).ifPresent(bin -> {
            candidates.add(new Path[]{bin.resolve("../app/ai"), bin.resolve("../runtime/Contents/Home")}); // macOS
            candidates.add(new Path[]{bin.resolve("app/ai"), bin.resolve("runtime")}); // Windows
            candidates.add(new Path[]{bin.resolve("../lib/app/ai"), bin.resolve("../lib/runtime")}); // Linux
        });
        String home = System.getProperty("java.home"); // not set in a native image
        if (home != null) {
            candidates.add(new Path[]{Path.of("../FXIconAI/target/dependency"), Path.of(home)});
            candidates.add(new Path[]{Path.of("FXIconAI/target/dependency"), Path.of(home)});
        }
        String executable = File.separatorChar == '\\' ? "java.exe" : "java";
        for (Path[] candidate : candidates) {
            Path java = candidate[1].resolve("bin").resolve(executable);
            if (Files.isDirectory(candidate[0]) && Files.isExecutable(java)) {
                return Optional.of(List.of(java.normalize().toString(), "-Xmx512m", "-XX:+UseSerialGC",
                        // The packaged runtime comes without the Graal compiler. Other runtimes may not know these.
                        "-XX:+IgnoreUnrecognizedVMOptions", "-XX:+UnlockExperimentalVMOptions",
                        "-XX:-EnableJVMCI", "-XX:-UseJVMCICompiler",
                        "--enable-native-access=ALL-UNNAMED", "-cp", candidate[0].normalize() + File.separator + "*",
                        MAIN, models.toString()));
            }
        }
        return Optional.empty();
    }
}
