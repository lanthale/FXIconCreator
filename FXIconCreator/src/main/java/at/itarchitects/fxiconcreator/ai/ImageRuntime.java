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
import java.util.stream.Stream;

/**
 * Runs stable-diffusion.cpp for pictures and llama.cpp for texts as programs of their own: a crash does not
 * affect the app, and all memory is free again after every task.
 */
final class ImageRuntime {

    /** Example: {@code |====>    | 1/4 - 1.25s/it}. Loading a model looks alike, but counts MB/s. */
    private static final Pattern STEP = Pattern.compile("\\| +(\\d+)/(\\d+) - .*(s/it|it/s)");
    private static final Pattern GRAPHICS = Pattern.compile("(?i)(MTL|Vulkan|CUDA|ROCm)\\d.*");
    private static final Pattern ERROR = Pattern.compile("\\[E] (.*?)( --- .*)?");

    private final List<String> drawing;
    private final List<String> writing;
    private Process process;
    private boolean stopped;

    /** @param writing empty if llama.cpp is missing; texts then fail */
    ImageRuntime(List<String> drawing, List<String> writing) {
        this.drawing = List.copyOf(drawing);
        this.writing = List.copyOf(writing);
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
        return find(folders, "sd-cli").map(sd -> {
            Path folder = Path.of(sd).getParent();
            List<Path> language = new ArrayList<>(List.of(folder.resolve("llm")));
            Path unpacked = folder.resolveSibling("llm"); // build tree, with or without a folder for the version
            language.add(unpacked);
            try (Stream<Path> versions = Files.list(unpacked)) {
                versions.filter(Files::isDirectory).forEach(language::add);
            } catch (IOException e) {
                // an installed app
            }
            return new ImageRuntime(List.of(sd), find(language, "llama-completion").map(List::of).orElse(List.of()));
        });
    }

    private static Optional<String> find(List<Path> folders, String program) {
        String file = File.separatorChar == '\\' ? program + ".exe" : program;
        return folders.stream().map(f -> f.resolve(file).toAbsolutePath().normalize()).filter(Files::isExecutable)
                .findFirst().map(Path::toString);
    }

    /**
     * True if there is a graphics unit to draw with. Fails if the program does not even start, for example
     * because the system is too old or has no Vulkan.
     */
    boolean hasGraphics() throws IOException, InterruptedException {
        List<String> devices = new ArrayList<>();
        run(drawing, Path.of("."), List.of("--list-devices"), null, devices::add);
        // llvmpipe is Vulkan on the processor.
        return devices.stream().anyMatch(d -> GRAPHICS.matcher(d).matches() && !d.contains("llvmpipe"));
    }

    /** @param progress from 0 to 1 */
    void draw(Path directory, List<String> arguments, DoubleConsumer progress) throws IOException, InterruptedException {
        run(drawing, directory, arguments, null, line -> {
            Matcher step = STEP.matcher(line);
            if (step.find()) {
                progress.accept(Double.parseDouble(step.group(1)) / Double.parseDouble(step.group(2)));
            }
        });
    }

    /** Returns what the text model answers. The messages of the program go to a file, not into the answer. */
    String write(Path directory, List<String> arguments) throws IOException, InterruptedException {
        if (writing.isEmpty()) {
            throw new IOException("llama.cpp is not part of this installation");
        }
        Path messages = directory.resolve("messages.txt");
        StringBuilder answer = new StringBuilder();
        try {
            run(writing, directory, arguments, messages, line -> answer.append(line).append('\n'));
            return answer.toString();
        } finally {
            Files.deleteIfExists(messages);
        }
    }

    /** @param messages file for the error output, or null to get it together with the normal output */
    private void run(List<String> command, Path directory, List<String> arguments, Path messages, Consumer<String> lines)
            throws IOException, InterruptedException {
        List<String> all = new ArrayList<>(command);
        all.addAll(arguments);
        Process started;
        synchronized (this) {
            if (stopped) {
                throw new InterruptedException();
            }
            ProcessBuilder builder = new ProcessBuilder(all).directory(directory.toFile());
            if (messages == null) {
                builder.redirectErrorStream(true);
            } else {
                builder.redirectError(messages.toFile());
            }
            started = builder.start();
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
            if (messages != null) {
                error = new String(Files.readAllBytes(messages), StandardCharsets.UTF_8).lines()
                        .filter(l -> !l.isBlank()).reduce((first, last) -> last).orElse(null);
            }
            throw new IOException(error != null ? error : Path.of(command.getFirst()).getFileName() + " ended with code " + exit);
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
