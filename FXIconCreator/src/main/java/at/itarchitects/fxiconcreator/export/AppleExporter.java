package at.itarchitects.fxiconcreator.export;

import at.itarchitects.fxiconcreator.design.DesignRenderer;
import at.itarchitects.fxiconcreator.design.IconDesign;
import at.itarchitects.fxiconcreator.design.IconDesign.Background;
import at.itarchitects.fxiconcreator.design.IconDesign.BackgroundShape;
import at.itarchitects.fxiconcreator.design.IconDesign.Glyph;
import at.itarchitects.fxiconcreator.design.IconDesign.Layer;
import at.itarchitects.fxiconcreator.design.PixelImage;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import javafx.scene.paint.Color;

/** icns for classic bundles, an Icon Composer document and an asset catalog entry for Xcode. */
final class AppleExporter {

    private static final JsonMapper JSON = new JsonMapper();
    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;
    private static final int MASTER = 1024;
    /** Apple's icon grid for macOS: the shape fills 824 of 1024 pixels, the rest is margin. */
    private static final int MAC_SHAPE = 824;

    private AppleExporter() {
    }

    static void exportMac(IconSource source, Path directory) throws IOException {
        Files.createDirectories(directory);
        double scale = macScale(source.at(MASTER));
        IcnsWriter.write(size -> onMacGrid(source, size, scale), directory.resolve("icon.icns"));
        writeIconComposer(source.design(), directory.resolve("AppIcon.icon"));

        Path set = directory.resolve("AppIcon.appiconset");
        ArrayNode images = NODES.arrayNode();
        for (int points : List.of(16, 32, 128, 256, 512)) {
            for (int density = 1; density <= 2; density++) {
                String name = "mac-" + points + (density == 2 ? "@2x" : "") + ".png";
                PngCodec.write(onMacGrid(source, points * density, scale), set.resolve(name));
                images.addObject().put("filename", name).put("idiom", "mac")
                        .put("scale", density + "x").put("size", points + "x" + points);
            }
        }
        writeContents(set, images);
    }

    /** How much the design must shrink to keep the margin. 1 if it already does, like most finished macOS icons. */
    static double macScale(PixelImage master) {
        return Math.min(1, (double) MAC_SHAPE / master.visibleExtent());
    }

    private static PixelImage onMacGrid(IconSource source, int size, double scale) {
        int inner = 2 * (int) Math.ceil(size * scale / 2); // even, so that it can be centered exactly
        return inner >= size ? source.at(size) : source.at(inner).centeredOn(size);
    }

    static void exportIos(IconSource source, Path directory) throws IOException {
        Files.createDirectories(directory);
        IconDesign design = source.design();
        writeIconComposer(design, directory.resolve("AppIcon.icon"));

        Path set = directory.resolve("AppIcon.appiconset");
        Files.createDirectories(set);
        // iOS rounds the corners itself and rejects icons with an alpha channel.
        Background background = design.background();
        IconDesign fullBleed = background.shape() == BackgroundShape.NONE
                ? design.withBackground(Background.plain(BackgroundShape.SQUARE, Color.WHITE))
                : design.withBackground(background.withShape(BackgroundShape.SQUARE));
        PixelImage light = DesignRenderer.render(fullBleed, MASTER).flattenedOn(0xFFFFFF);
        PixelImage symbol = DesignRenderer.render(design.forDarkSurface(), MASTER);
        Files.write(set.resolve("ios-light.png"), PngCodec.encode(light, false));
        Files.write(set.resolve("ios-dark.png"), PngCodec.encode(symbol));
        Files.write(set.resolve("ios-tinted.png"), PngCodec.encode(symbol.grayscale().flattenedOn(0), false));

        ArrayNode images = NODES.arrayNode();
        for (String appearance : List.of("light", "dark", "tinted")) {
            ObjectNode image = images.addObject();
            if (!appearance.equals("light")) {
                image.putArray("appearances").addObject().put("appearance", "luminosity").put("value", appearance);
            }
            image.put("filename", "ios-" + appearance + ".png").put("idiom", "universal")
                    .put("platform", "ios").put("size", "1024x1024");
        }
        writeContents(set, images);
    }

    private static void writeContents(Path set, ArrayNode images) throws IOException {
        ObjectNode contents = NODES.objectNode();
        contents.set("images", images);
        contents.putObject("info").put("author", "FXIconCreator").put("version", 1);
        write(contents, set.resolve("Contents.json"));
    }

    /**
     * Apple does not document icon.json. This only uses keys that Icon Composer writes itself and that
     * actool accepts.
     */
    private static void writeIconComposer(IconDesign design, Path bundle) throws IOException {
        Path assets = bundle.resolve("Assets");
        Files.createDirectories(assets);
        ObjectNode root = NODES.objectNode();
        Background background = design.background();
        if (background.shape() == BackgroundShape.NONE) {
            root.put("fill", "automatic");
        } else {
            root.set("fill", fill(background));
        }

        ObjectNode group = root.putArray("groups").addObject();
        ArrayNode layers = group.putArray("layers");
        List<Layer> all = design.layers();
        for (int i = all.size() - 1; i >= 0; i--) { // Icon Composer lists the topmost layer first
            Layer layer = all.get(i);
            String name = "Layer" + (i + 1);
            IconDesign single = new IconDesign(Background.NONE, List.of(layer));
            String file = name + (single.isVector() ? ".svg" : ".png");
            if (single.isVector()) {
                DesignRenderer.writeSvg(single, MASTER, assets.resolve(file));
            } else {
                PngCodec.write(DesignRenderer.render(single, MASTER), assets.resolve(file));
            }
            layers.addObject().put("glass", layer instanceof Glyph).put("image-name", file).put("name", name);
        }
        group.putObject("shadow").put("kind", "neutral").put("opacity", 0.5);
        group.putObject("translucency").put("enabled", false).put("value", 0.5);
        root.putObject("supported-platforms").put("squares", "shared");
        write(root, bundle.resolve("icon.json"));
    }

    private static ObjectNode fill(Background background) {
        ObjectNode fill = NODES.objectNode();
        if (background.end() == null) {
            return fill.put("solid", color(background.start()));
        }
        fill.putArray("linear-gradient").add(color(background.start())).add(color(background.end()));
        double radians = Math.toRadians(background.angle());
        double dx = Math.cos(radians) / 2;
        double dy = Math.sin(radians) / 2;
        ObjectNode orientation = fill.putObject("orientation");
        orientation.putObject("start").put("x", 0.5 - dx).put("y", 0.5 - dy);
        orientation.putObject("stop").put("x", 0.5 + dx).put("y", 0.5 + dy);
        return fill;
    }

    private static String color(Color c) {
        return String.format(Locale.ROOT, "srgb:%.5f,%.5f,%.5f,%.5f",
                c.getRed(), c.getGreen(), c.getBlue(), c.getOpacity());
    }

    private static void write(ObjectNode json, Path target) throws IOException {
        Files.writeString(target, JSON.writerWithDefaultPrettyPrinter().writeValueAsString(json) + "\n");
    }
}
