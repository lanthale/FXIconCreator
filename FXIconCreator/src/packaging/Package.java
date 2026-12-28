import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Builds the installer. Maven runs this file directly, on every platform.
 *
 * <pre>
 *   java Package.java icon   key=value...   writes target/icon.res, which the linker puts into the .exe
 *   java Package.java native key=value...   the native binary
 *   java Package.java jvm    key=value...   everything on a Java runtime, as a fallback
 * </pre>
 *
 * jpackage only knows Java applications. For the native package it therefore builds a normal application
 * image first. This program then replaces the launcher by the native binary. The Java runtime stays, as small as possible:
 * the native binary does not use it, but jpackage refuses to build an installer without one.
 */
public class Package {

    private static final String OS = System.getProperty("os.name").toLowerCase();
    private static final boolean MAC = OS.contains("mac");
    private static final boolean WINDOWS = OS.contains("win") && !MAC;
    private static final Path JAVA = Path.of(System.getProperty("java.home"));

    private static final String APP_MODULES = "java.base,java.desktop,java.logging,java.net.http,java.prefs"
            + ",java.scripting,java.xml,jdk.management,jdk.unsupported"
            + ",javafx.base,javafx.graphics,javafx.controls,javafx.fxml";

    private final Map<String, String> options = new HashMap<>();
    private final Path base;
    private final Path target;
    private final Path work;
    private final String name;

    public static void main(String[] args) throws Exception {
        if (MAC && !System.getProperty("os.arch").equals("aarch64")) {
            throw new IllegalStateException("Macs with an Intel processor are not supported. Build on Apple silicon.");
        }
        Package build = new Package(args);
        switch (args[0]) {
            case "icon" -> Files.write(build.target.resolve("icon.res"),
                    iconResource(Files.readAllBytes(build.base.resolve("res/win/icon.ico"))));
            case "native" -> build.run(true);
            case "jvm" -> build.run(false);
            default -> throw new IllegalArgumentException(args[0]);
        }
    }

    private Package(String[] args) {
        for (String arg : args) {
            int split = arg.indexOf('=');
            if (split > 0) {
                options.put(arg.substring(0, split), arg.substring(split + 1));
            }
        }
        base = Path.of(options.get("base"));
        target = base.resolve("target");
        work = target.resolve("installer");
        name = options.get("name");
    }

    private void run(boolean nativeImage) throws Exception {
        if (System.getProperty("java.vendor.version", "").contains("Oracle GraalVM")) {
            System.err.println("WARNING: Built with Oracle GraalVM. Its license does not fit the GPL, so do not publish"
                    + " this package. Use GraalVM Community Edition for releases.");
        }
        delete(work);
        Files.createDirectories(work);
        Path runtime = runtime(nativeImage);
        Path image = applicationImage(runtime, nativeImage);
        if (nativeImage) {
            replaceLauncher(image);
        }
        if (MAC) {
            layeredIcon(image);
            // The content has changed, so the signature must be renewed. "-" needs no certificate.
            exec("codesign", "--force", "--deep", "--sign", options.getOrDefault("sign", "-"), image.toString());
        }
        if (!"app-image".equals(options.get("type"))) {
            installer(image);
        }
        System.out.println("Created " + image);
    }

    private Path runtime(boolean nativeImage) throws Exception {
        Path runtime = work.resolve("runtime");
        List<String> command = new ArrayList<>(List.of(tool("jlink"), "--output", runtime.toString(),
                "--strip-debug", "--no-header-files", "--no-man-pages", "--compress", "zip-6",
                "--add-modules", nativeImage ? "java.base" : APP_MODULES));
        if (!nativeImage) {
            Collections.addAll(command, "--module-path", target.resolve("javafx").toString());
        }
        exec(command.toArray(String[]::new));
        for (String library : List.of("lib/libjvmcicompiler.dylib", "lib/libjvmcicompiler.so", "bin/jvmcicompiler.dll")) {
            if (nativeImage) {
                Files.deleteIfExists(runtime.resolve(library)); // 40 MB
            }
        }
        return runtime;
    }

    private Path applicationImage(Path runtime, boolean nativeImage) throws Exception {
        Path input = Files.createDirectories(work.resolve("input"));
        if (Files.isDirectory(target.resolve("ai"))) {
            imageRuntime(target.resolve("ai"), Files.createDirectories(input.resolve("ai")));
            languageRuntime(target.resolve("llm"), Files.createDirectories(input.resolve("ai/llm")));
        }
        Files.copy(base.resolve("../LICENSE"), input.resolve("LICENSE"));
        String mainJar = options.get("jar");
        if (nativeImage) {
            Files.copy(target.resolve("dependency").resolve(mainJar), input.resolve(mainJar));
        } else {
            copy(target.resolve("dependency"), input);
        }
        String icon = MAC ? "osx/icon.icns" : WINDOWS ? "win/icon.ico" : "linux/icon.png";
        List<String> command = new ArrayList<>(List.of(tool("jpackage"), "--type", "app-image", "--name", name,
                "--dest", work.toString(), "--input", input.toString(), "--runtime-image", runtime.toString(),
                "--main-jar", mainJar, "--main-class", options.get("main"),
                "--icon", base.resolve("res").resolve(icon).toString(),
                "--app-version", options.get("version"), "--vendor", options.get("vendor"),
                "--copyright", "(C) " + options.get("vendor"), "--description", options.get("description"),
                "--java-options", "--enable-native-access=ALL-UNNAMED,javafx.graphics"));
        if (MAC) {
            Collections.addAll(command, "--mac-package-identifier", options.get("id"));
        }
        exec(command.toArray(String[]::new));
        return work.resolve(MAC ? name + ".app" : name);
    }

    /** Copies what the app needs of stable-diffusion.cpp: the program, its libraries and the licenses. */
    private static void imageRuntime(Path from, Path to) throws Exception {
        try (Stream<Path> files = Files.list(from)) {
            for (Path file : files.filter(f -> !f.getFileName().toString().matches("(sd|start)-server.*")).toList()) {
                Path copy = to.resolve(file.getFileName());
                Files.copy(file, copy, StandardCopyOption.COPY_ATTRIBUTES);
                if (MAC && !file.toString().endsWith(".txt")) { // half of it is for Intel processors
                    exec("lipo", file.toString(), "-thin", "arm64", "-output", copy.toString());
                }
            }
        }
        to.resolve(WINDOWS ? "sd-cli.exe" : "sd-cli").toFile().setExecutable(true);
        if (WINDOWS) {
            // The Visual C++ runtime is not part of Windows. Microsoft allows to ship these files with an app.
            Path system = Path.of(System.getenv("SystemRoot"), "System32");
            for (String library : List.of("msvcp140", "msvcp140_codecvt_ids", "vcruntime140", "vcruntime140_1", "vcomp140")) {
                Files.copy(system.resolve(library + ".dll"), to.resolve(library + ".dll"));
            }
        }
    }

    /**
     * Copies what the app needs of llama.cpp: one of its many programs, the libraries and the licenses. The
     * libraries are there under up to three names; the one with a single number is what the program looks for.
     */
    private static void languageRuntime(Path from, Path to) throws IOException {
        try (Stream<Path> files = Files.walk(from)) {
            for (Path file : files.filter(f -> !Files.isDirectory(f)).toList()) {
                String name = file.getFileName().toString();
                boolean library = name.matches("(lib)?(ggml|llama|llama-common|llama-completion-impl|omp)"
                        + "(-(base|blas|metal|vulkan|rpc|cpu[-\\w]*))?(\\.\\d+)?\\.(dylib|dll|so)(\\.\\d+)?");
                boolean otherName = Files.isSymbolicLink(file) && !name.matches(".*\\.\\d+(\\.dylib)?");
                if (library && !otherName || name.matches("llama-completion(\\.exe)?")) {
                    Files.copy(file, to.resolve(name)); // the content, not the link
                    to.resolve(name).toFile().setExecutable(true);
                } else if (name.startsWith("LICENSE")) {
                    Files.copy(file, to.resolve(name));
                }
            }
        }
        if (WINDOWS) {
            for (String library : List.of("msvcp140", "vcruntime140", "vcruntime140_1")) {
                Files.copy(to.resolveSibling(library + ".dll"), to.resolve(library + ".dll"));
            }
        }
    }

    /** Since macOS 26 the system draws icons from layers. Older versions use the .icns file. */
    private void layeredIcon(Path image) throws Exception {
        Files.copy(base.resolve("res/osx/Assets.car"), image.resolve("Contents/Resources/Assets.car"));
        exec("plutil", "-insert", "CFBundleIconName", "-string", "AppIcon", image.resolve("Contents/Info.plist").toString());
    }

    private void replaceLauncher(Path image) throws IOException {
        Path folder = image.resolve(MAC ? "Contents/MacOS" : WINDOWS ? "." : "bin").normalize();
        String file = WINDOWS ? name + ".exe" : name;
        Path launcher = folder.resolve(file);
        launcher.toFile().setWritable(true); // jpackage makes it read-only
        Files.copy(target.resolve(WINDOWS ? "native.exe" : "native"), launcher, StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.COPY_ATTRIBUTES);
        // Some libraries of the JDK cannot be linked into the binary. native-image puts them next to it.
        try (Stream<Path> files = Files.list(target)) {
            for (Path library : files.filter(p -> p.toString().matches(".*\\.(dll|so|dylib)")).toList()) {
                Files.copy(library, folder.resolve(library.getFileName()), StandardCopyOption.REPLACE_EXISTING);
            }
        }
    }

    private void installer(Path image) throws Exception {
        List<String> command = new ArrayList<>(List.of(tool("jpackage"), "--type", MAC ? "dmg" : WINDOWS ? "msi" : "deb",
                "--name", name, "--app-image", image.toString(), "--dest", target.toString(),
                "--app-version", options.get("version"), "--vendor", options.get("vendor")));
        if (WINDOWS) {
            Collections.addAll(command, "--win-menu", "--win-menu-group", options.get("vendor"),
                    "--win-upgrade-uuid", options.get("upgrade"));
        } else if (!MAC) {
            Collections.addAll(command, "--linux-shortcut", "--linux-menu-group", "Graphics;Development;",
                    "--linux-package-deps", "libvulkan1, libgomp1, libssl3"); // for stable-diffusion.cpp and llama.cpp
        }
        exec(command.toArray(String[]::new));
    }

    /** Converts an .ico file to a compiled resource file (.res), so no resource compiler is needed. */
    static byte[] iconResource(byte[] ico) throws IOException {
        ByteBuffer in = ByteBuffer.wrap(ico).order(ByteOrder.LITTLE_ENDIAN);
        int count = in.getShort(4);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        resource(out, 0, 0, 0, new byte[0]);
        ByteBuffer group = ByteBuffer.allocate(6 + 14 * count).order(ByteOrder.LITTLE_ENDIAN);
        group.put(ico, 0, 6);
        for (int i = 0; i < count; i++) {
            int entry = 6 + 16 * i;
            byte[] image = new byte[in.getInt(entry + 8)];
            in.get(in.getInt(entry + 12), image);
            resource(out, 3, i + 1, 0x1010, image);
            group.put(ico, entry, 12).putShort((short) (i + 1));
        }
        resource(out, 14, 1, 0x1030, group.array());
        return out.toByteArray();
    }

    private static void resource(OutputStream out, int type, int id, int flags, byte[] data) throws IOException {
        ByteBuffer header = ByteBuffer.allocate(32).order(ByteOrder.LITTLE_ENDIAN);
        header.putInt(data.length).putInt(32);
        header.putShort((short) 0xFFFF).putShort((short) type).putShort((short) 0xFFFF).putShort((short) id);
        header.putInt(0).putShort((short) flags).putShort((short) (type == 0 ? 0 : 1033));
        out.write(header.array());
        out.write(data);
        out.write(new byte[(4 - data.length % 4) % 4]);
    }

    private static String tool(String name) {
        return JAVA.resolve("bin").resolve(WINDOWS ? name + ".exe" : name).toString();
    }

    private static void exec(String... command) throws IOException, InterruptedException {
        System.out.println(String.join(" ", command));
        int exit = new ProcessBuilder(command).inheritIO().start().waitFor();
        if (exit != 0) {
            throw new IOException(command[0] + " ended with " + exit);
        }
    }

    private static void copy(Path from, Path to) throws IOException {
        try (Stream<Path> files = Files.walk(from)) {
            for (Path file : files.toList()) {
                Path copy = to.resolve(from.relativize(file).toString());
                if (Files.isDirectory(file)) {
                    Files.createDirectories(copy);
                } else {
                    Files.copy(file, copy, StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }
    }

    private static void delete(Path folder) throws IOException {
        if (Files.exists(folder)) {
            try (Stream<Path> files = Files.walk(folder)) {
                for (Path file : files.sorted(Collections.reverseOrder()).toList()) {
                    file.toFile().setWritable(true);
                    Files.delete(file);
                }
            }
        }
    }
}
