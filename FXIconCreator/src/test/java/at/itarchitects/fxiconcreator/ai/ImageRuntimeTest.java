package at.itarchitects.fxiconcreator.ai;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import at.itarchitects.fxiconcreator.ai.Drawing.Style;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

/** Uses a small Java program in place of stable-diffusion.cpp. */
@Timeout(60)
class ImageRuntimeTest {

    @TempDir
    Path dir;

    private ImageRuntime runtime(String body) throws IOException {
        Path source = dir.resolve("Fake.java");
        Files.writeString(source, "import java.nio.file.*; import java.util.*; public class Fake { public static void main(String[] a)"
                + " throws Exception { List<String> args = List.of(a); " + body + " } }");
        List<String> command = List.of(Path.of(System.getProperty("java.home"), "bin", "java").toString(), source.toString());
        return new ImageRuntime(command, command);
    }

    @Test
    void recognizesGraphics() throws Exception {
        assertTrue(runtime("System.out.println(\"MTL0\\tApple M5\\nCPU\\tApple M5\");").hasGraphics());
        assertTrue(runtime("System.out.println(\"Vulkan0\\tNVIDIA\");").hasGraphics());
        assertFalse(runtime("System.out.println(\"BLAS\\tAccelerate\\nCPU\\tIntel\");").hasGraphics());
        assertFalse(runtime("System.out.println(\"Vulkan0\\tllvmpipe (LLVM 20)\");").hasGraphics());
    }

    @Test
    void passesTextAndPictureAndReportsProgress() throws Exception {
        CreativeService service = new CreativeService(runtime("""
                System.out.print("  |===>  | 32/298 - 595.72MB/s\\r  |==>  | 1/4 - 1.25s/it\\r  |====>  | 4/4 - 2.00it/s\\n");
                Path input = Path.of(args.get(args.indexOf("--ref-image") + 1));
                String prompt = Files.readString(Path.of(args.get(args.indexOf("--prompt-file") + 1)));
                Files.writeString(Path.of(args.get(args.indexOf("--output") + 1)), prompt + Files.readString(input));
                """), new ModelStore(dir));
        List<Double> progress = new ArrayList<>();
        Drawing base = new Drawing("PNG".getBytes(), "Eule", Style.ILLUSTRATION, Map.of(), 1, Drawing.DRAFT);
        Drawing changed = service.change(base, "grün, \"schön\"", 2, progress::add).get();
        assertArrayEquals("grün, \"schön\"PNG".getBytes("UTF-8"), changed.png());
        assertEquals("Eule, grün, \"schön\"", changed.description());
        assertEquals(List.of(0.25, 1.0), progress);
        assertFalse(Files.exists(dir.resolve("prompt.txt")));
        assertFalse(Files.exists(dir.resolve("input.png")));
    }

    @Test
    void reportsTheErrorOfTheProgram() throws Exception {
        CreativeService service = new CreativeService(
                runtime("System.err.println(\"[E] out of memory --- a.cpp:12\"); System.exit(1);"), new ModelStore(dir));
        ExecutionException e = assertThrows(ExecutionException.class,
                () -> service.draw("x", Style.ILLUSTRATION, Map.of(), 1, p -> { }).get());
        assertEquals("out of memory", e.getCause().getMessage());
    }

    @Test
    void keepsMessagesOutOfTheAnswer() throws Exception {
        CreativeService service = new CreativeService(runtime("""
                System.err.println("loading");
                String prompt = Files.readString(Path.of(args.get(args.indexOf("--file") + 1)));
                System.out.println(prompt.contains("Purpose:") ? "a golden lock with a shield, purple background"
                        : prompt.contains("Übung") ? "exercise\\npurpose" : "missing\\nthing");
                """), new ModelStore(dir));
        assertEquals(List.of("a golden lock with a shield, purple background"), service.suggest("Übung").get());
        assertFalse(Files.exists(dir.resolve("prompt.txt")));
        assertFalse(Files.exists(dir.resolve("messages.txt")));

        CreativeService broken = new CreativeService(
                runtime("System.err.println(\"loading\\nno memory\"); System.exit(1);"), new ModelStore(dir));
        ExecutionException e = assertThrows(ExecutionException.class, () -> broken.suggest("x").get());
        assertEquals("no memory", e.getCause().getMessage());
    }

    @Test
    void stopEndsTheProgramAndAllowsNewWork() throws Exception {
        CreativeService service = new CreativeService(runtime("""
                if (args.contains("--list-devices")) { System.out.println("MTL0"); return; }
                System.out.println("| 1/4 - 1.25s/it");
                Thread.sleep(50000);
                """), new ModelStore(dir));
        CompletableFuture<Void> started = new CompletableFuture<>();
        CompletableFuture<Drawing> drawing = service.draw("x", Style.ILLUSTRATION, Map.of(), 1, p -> started.complete(null));
        started.get(30, TimeUnit.SECONDS);
        service.stop();
        assertThrows(ExecutionException.class, () -> drawing.get(5, TimeUnit.SECONDS));
        assertFalse(service.probe().get(30, TimeUnit.SECONDS).installed());
    }

    @Test
    void sumsUpWhatIsMissing() {
        ModelStore store = new ModelStore(dir);
        assertFalse(store.isInstalled());
        assertEquals(Arrays.stream(ModelFile.values()).mapToLong(f -> f.bytes).sum(), store.missingBytes());
    }
}
