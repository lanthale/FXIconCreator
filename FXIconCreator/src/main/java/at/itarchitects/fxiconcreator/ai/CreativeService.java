package at.itarchitects.fxiconcreator.ai;

import at.itarchitects.fxiconcreator.ai.Drawing.Style;
import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.DoubleConsumer;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Draws icons from words, one task after the other. All methods return at once; results and progress arrive
 * on a background thread.
 */
public final class CreativeService {

    public enum Reason {
        OK, NOT_STARTING, TOO_LITTLE_MEMORY, NO_GRAPHICS
    }

    /**
     * @param reason why this computer is not suitable, or OK
     * @param installed true if the model has been downloaded
     * @param missingBytes size of the download
     */
    public record Status(Reason reason, boolean installed, long missingBytes) {
    }

    private static final Logger LOG = Logger.getLogger(CreativeService.class.getName());
    /** Computers with 8 GB report a little less, because the graphics unit reserves some. */
    private static final long SMALLEST_MEMORY = 7_000_000_000L;
    /**
     * How much of the draft is drawn anew in full size. This gives sharper lines without changing the
     * picture; with 0.3 the colors were already different. Only the last two of the steps are needed for it.
     */
    private static final List<String> ENLARGE = List.of("--strength", "0.15", "--steps", "8", "--init-img");
    private static final List<String> DRAW = List.of("--steps", "4"); // the model was distilled for this number
    private static final List<String> CHANGE = List.of("--steps", "4", "--ref-image");

    private final ImageRuntime runtime;
    private final ModelStore store;
    private final ExecutorService executor = Executors.newSingleThreadExecutor(
            Thread.ofPlatform().daemon().name("ai").factory());
    private Future<?> current;

    CreativeService(ImageRuntime runtime, ModelStore store) {
        this.runtime = runtime;
        this.store = store;
    }

    /** Empty if stable-diffusion.cpp is not part of this installation. */
    public static Optional<CreativeService> find(Path models) {
        return ImageRuntime.find().map(r -> new CreativeService(r, new ModelStore(models)));
    }

    public CompletableFuture<Status> probe() {
        return submit(() -> new Status(check(), store.isInstalled(), store.missingBytes()));
    }

    private Reason check() throws InterruptedException {
        try {
            if (!runtime.hasGraphics()) {
                return Reason.NO_GRAPHICS;
            }
        } catch (IOException e) {
            LOG.log(Level.WARNING, "stable-diffusion.cpp does not start", e);
            return Reason.NOT_STARTING;
        }
        return totalMemory() < SMALLEST_MEMORY ? Reason.TOO_LITTLE_MEMORY : Reason.OK;
    }

    private static long totalMemory() {
        if (ManagementFactory.getOperatingSystemMXBean() instanceof com.sun.management.OperatingSystemMXBean system) {
            return system.getTotalMemorySize();
        }
        return Long.MAX_VALUE; // unknown, so let the user try
    }

    public CompletableFuture<Void> download(DoubleConsumer progress) {
        return submit(() -> {
            store.download(progress);
            return null;
        });
    }

    public CompletableFuture<Void> delete() {
        return submit(() -> {
            store.delete();
            return null;
        });
    }

    /**
     * Thinks up three motifs for an idea such as "password manager". For an idea that already describes something
     * visible there is only one, its English translation.
     */
    public CompletableFuture<List<String>> suggest(String idea) {
        return submit(() -> Motifs.suggest(idea, this::write));
    }

    private String write(String prompt, int maxTokens, double temperature) throws IOException, InterruptedException {
        Path promptFile = store.directory().resolve("prompt.txt");
        try {
            Files.writeString(promptFile, prompt);
            return runtime.write(store.directory(), List.of("--model", ModelFile.TEXT.file,
                    "--file", promptFile.getFileName().toString(), "--no-escape", "--no-display-prompt", "--no-conversation",
                    "--simple-io", "--no-warmup", "--offline", "--ctx-size", "2048", "--predict", Integer.toString(maxTokens),
                    "--temp", Double.toString(temperature), "--top-p", "0.8", "--top-k", "20"));
        } finally {
            Files.deleteIfExists(promptFile);
        }
    }

    /** @param parts see {@link Drawing#parts} */
    public CompletableFuture<Drawing> draw(String description, Style style, Map<String, String> parts, long seed,
            DoubleConsumer progress) {
        return submit(() -> new Drawing(run(style.prompt(description, parts), seed, Drawing.DRAFT, DRAW, null, progress),
                description, style, parts, seed, Drawing.DRAFT));
    }

    /** Finds out what should change in a symbol. */
    public CompletableFuture<Wish> understand(Drawing symbol, String wish) {
        return submit(() -> Wish.read(symbol.sign(), wish, this::write));
    }

    /** Changes an illustration as told, for example "make the background green". */
    public CompletableFuture<Drawing> change(Drawing base, String wish, long seed, DoubleConsumer progress) {
        return submit(() -> new Drawing(run(wish, seed, Drawing.DRAFT, CHANGE, base.png(), progress),
                base.description() + ", " + wish, base.style(), base.parts(), seed, Drawing.DRAFT));
    }

    /** @param enlarged the draft, already scaled to the full size, as PNG */
    public CompletableFuture<Drawing> refine(Drawing draft, byte[] enlarged, DoubleConsumer progress) {
        return submit(() -> new Drawing(run(draft.style().prompt(draft.description(), draft.parts()), draft.seed(), Drawing.FULL,
                ENLARGE, enlarged, progress),
                draft.description(), draft.style(), draft.parts(), draft.seed(), Drawing.FULL));
    }

    /**
     * Texts and pictures are passed as files with relative names, so neither quotes nor umlauts in the text
     * or in the name of the user can get damaged on the command line.
     *
     * @param options the last one takes the name of the picture, if there is one
     */
    private byte[] run(String prompt, long seed, int size, List<String> options, byte[] picture, DoubleConsumer progress)
            throws IOException, InterruptedException {
        Path directory = store.directory();
        Path promptFile = directory.resolve("prompt.txt");
        Path input = directory.resolve("input.png");
        Path output = directory.resolve("output.png");
        try {
            Files.writeString(promptFile, prompt);
            List<String> arguments = new ArrayList<>(List.of(
                    "--diffusion-model", ModelFile.IMAGE.file, "--llm", ModelFile.TEXT.file, "--vae", ModelFile.DECODER.file,
                    "--prompt-file", promptFile.getFileName().toString(), "--output", output.getFileName().toString(),
                    "--cfg-scale", "1", "--seed", Long.toString(seed),
                    "--width", Integer.toString(size), "--height", Integer.toString(size), "--disable-image-metadata"));
            arguments.addAll(options);
            if (picture != null) {
                Files.write(input, picture);
                arguments.add(input.getFileName().toString());
            }
            runtime.draw(directory, arguments, progress);
            return Files.readAllBytes(output);
        } finally {
            for (Path file : List.of(promptFile, input, output)) {
                Files.deleteIfExists(file);
            }
        }
    }

    private synchronized <T> CompletableFuture<T> submit(Callable<T> work) {
        CompletableFuture<T> result = new CompletableFuture<>();
        current = executor.submit(() -> {
            try {
                runtime.allow();
                result.complete(work.call());
            } catch (Throwable t) {
                result.completeExceptionally(t);
            }
        });
        return result;
    }

    /** Cancels what is running and frees its memory. The service can still be used afterwards. */
    public synchronized void stop() {
        if (current != null) {
            current.cancel(true); // ends a download
            runtime.stop();
        }
    }
}
