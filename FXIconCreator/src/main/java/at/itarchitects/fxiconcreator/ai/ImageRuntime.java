package at.itarchitects.fxiconcreator.ai;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Runs stable-diffusion.cpp as a program of its own: a crash does not affect the app, and all memory is
 * free again after every picture.
 */
final class ImageRuntime {

    /** Example: {@code |====>    | 1/4 - 1.25s/it}. Loading a model looks alike, but counts MB/s. */
    private static final Pattern STEP = Pattern.compile("\\| +(\\d+)/(\\d+) - .*(s/it|it/s)");
    private static final Pattern GRAPHICS = Pattern.compile("(?i)(MTL|Vulkan|CUDA|ROCm)\\d.*");
    private static final Pattern ERROR = Pattern.compile("\\[E] (.*?)( --- .*)?");

    private final List<String> command;
    private Process process;
    private boolean stopped;

    ImageRuntime(List<String> command) {
        this.command = List.copyOf(command);
    }

    /** Finds the program that the installer puts next to the app, or that of a build tree. */
    static Optional<ImageRuntime> find() {
        List<Path> folders = new ArrayList<>();
        ProcessHandle.current().info().command().map(Path::of).map(Path::getParent).ifPresent(bin -> {
            folders.add(bin.resolve("../app/ai")); // macOS
            folders.add(bin.resolve("app/ai")); // Windows
            folders.add(bin.resolve("../lib/app/ai")); // Linux
        });
        if (System.getProperty("java.home") != null) { // not set in a native image
            folders.add(Path.of("target/ai"));
            folders.add(Path.of("FXIconCreator/target/ai"));
            // The package with a Java runtime starts from there, not from the launcher.
            Optional.ofNullable(System.getProperty("jpackage.app-path")).map(Path::of).map(Path::getParent).ifPresent(bin -> {
                folders.add(bin.resolve("../app/ai"));
                folders.add(bin.resolve("app/ai"));
                folders.add(bin.resolve("../lib/app/ai"));
            });
        }
        String executable = File.separatorChar == '\\' ? "sd-cli.exe" : "sd-cli";
        return folders.stream().map(f -> f.resolve(executable).toAbsolutePath().normalize()).filter(Files::isExecutable)
                .findFirst().map(p -> new ImageRuntime(List.of(p.toString())));
    }

    /**
     * True if there is a graphics unit to draw with. Fails if the program does not even start, for example
     * because the system is too old or has no Vulkan.
     */
    boolean hasGraphics() throws IOException, InterruptedException {
        List<String> devices = new ArrayList<>();
        run(Path.of("."), List.of("--list-devices"), devices::add);
        // llvmpipe is Vulkan on the processor.
        return devices.stream().anyMatch(d -> GRAPHICS.matcher(d).matches() && !d.contains("llvmpipe"));
    }

    /** @param progress from 0 to 1 */
    void draw(Path directory, List<String> arguments, DoubleConsumer progress) throws IOException, InterruptedException {
        run(directory, arguments, line -> {
            Matcher step = STEP.matcher(line);
            if (step.find()) {
                progress.accept(Double.parseDouble(step.group(1)) / Double.parseDouble(step.group(2)));
            }
        });
    }

    private void run(Path directory, List<String> arguments, Consumer<String> lines) throws IOException, InterruptedException {
        List<String> all = new ArrayList<>(command);
        all.addAll(arguments);
        Process started;
        synchronized (this) {
            if (stopped) {
                throw new InterruptedException();
            }
            started = new ProcessBuilder(all).directory(directory.toFile()).redirectErrorStream(true).start();
            process = started;
        }
        String error = null;
        started.getOutputStream().close();
        try (BufferedReader reader = started.inputReader(StandardCharsets.UTF_8)) {
            for (String line = reader.readLine(); line != null; line = reader.readLine()) {
                Matcher matcher = ERROR.matcher(line);
                if (matcher.matches()) {
                    error = matcher.group(1);
                }
                lines.accept(line);
            }
        } finally {
            started.destroy();
        }
        int exit = started.waitFor();
        synchronized (this) {
            if (stopped) {
                throw new InterruptedException();
            }
        }
        if (exit != 0) {
            throw new IOException(error != null ? error : "stable-diffusion.cpp ended with code " + exit);
        }
    }

    /** Ends a running program. Later calls fail until {@link #allow}. */
    synchronized void stop() {
        stopped = true;
        if (process != null) {
            process.destroyForcibly();
        }
    }

    synchronized void allow() {
        stopped = false;
    }
}
