package at.itarchitects.fxiconcreator.design;

import at.itarchitects.fxiconcreator.design.IconDesign.Background;
import at.itarchitects.fxiconcreator.design.IconDesign.Bitmap;
import at.itarchitects.fxiconcreator.design.IconDesign.Form;
import at.itarchitects.fxiconcreator.design.IconDesign.Glyph;
import at.itarchitects.fxiconcreator.design.IconDesign.Layer;
import at.itarchitects.fxiconcreator.design.IconDesign.Placement;
import at.itarchitects.fxiconcreator.design.IconDesign.Vector;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.Supplier;
import javafx.application.Platform;
import javafx.geometry.BoundingBox;
import javafx.geometry.Bounds;
import javafx.geometry.Rectangle2D;
import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.SnapshotParameters;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.image.PixelFormat;
import javafx.scene.image.WritableImage;
import javafx.scene.paint.Color;
import javafx.scene.paint.CycleMethod;
import javafx.scene.paint.LinearGradient;
import javafx.scene.paint.Paint;
import javafx.scene.paint.Stop;
import javafx.scene.shape.Circle;
import javafx.scene.shape.Polygon;
import javafx.scene.shape.Rectangle;
import javafx.scene.shape.Shape;
import javafx.scene.transform.Transform;

/** Turns an {@link IconDesign} into pixels or SVG. Safe to call from any thread. */
public final class DesignRenderer {

    private static final double CANVAS = IconDesign.CANVAS;
    /** Corner radius of the rounded background, as a fraction of the canvas. */
    private static final double CORNER = 0.225;

    private DesignRenderer() {
    }

    public static PixelImage render(IconDesign design, int size) {
        return onFxThread(() -> {
            WritableImage image = snapshot(design, size);
            int[] argb = new int[size * size];
            image.getPixelReader().getPixels(0, 0, size, size, PixelFormat.getIntArgbInstance(), argb, 0, size);
            return new PixelImage(size, argb);
        });
    }

    public static Image renderImage(IconDesign design, int size) {
        return onFxThread(() -> snapshot(design, size));
    }

    /** Writes the design as SVG with a {@code size x size} view box. */
    public static void writeSvg(IconDesign design, int size, Path target) throws IOException {
        if (!design.isVector()) {
            throw new IOException("A design that contains a PNG cannot be written as SVG");
        }
        String svg = onFxThread(() -> {
            SvgWriter writer = new SvgWriter(size);
            writer.background(design.background(), CORNER * CANVAS);
            for (Layer layer : design.layers()) {
                Node node = node(layer, size);
                if (layer instanceof Vector vector) {
                    writer.document(vector.document(), node.getLocalToParentTransform());
                } else {
                    writer.shape((Shape) node);
                }
            }
            return writer.toString();
        });
        Files.writeString(target, svg);
    }

    private static WritableImage snapshot(IconDesign design, int size) {
        Group root = new Group(buildNode(design, size));
        SnapshotParameters parameters = new SnapshotParameters();
        parameters.setFill(Color.TRANSPARENT);
        parameters.setTransform(Transform.scale(size / CANVAS, size / CANVAS));
        parameters.setViewport(new Rectangle2D(0, 0, size, size));
        return root.snapshot(parameters, new WritableImage(size, size));
    }

    /** The scene graph of a design in canvas coordinates. FX thread only. */
    static Node buildNode(IconDesign design, int targetSize) {
        Group group = new Group();
        Shape background = background(design.background());
        if (background != null) {
            group.getChildren().add(background);
        }
        for (Layer layer : design.layers()) {
            group.getChildren().add(node(layer, targetSize));
        }
        return group;
    }

    private static Shape background(Background background) {
        Shape shape = switch (background.shape()) {
            case NONE -> null;
            case SQUARE -> new Rectangle(CANVAS, CANVAS);
            case ROUNDED -> {
                Rectangle r = new Rectangle(CANVAS, CANVAS);
                r.setArcWidth(2 * CORNER * CANVAS);
                r.setArcHeight(2 * CORNER * CANVAS);
                yield r;
            }
            case CIRCLE -> new Circle(CANVAS / 2, CANVAS / 2, CANVAS / 2);
        };
        if (shape != null) {
            shape.setFill(paint(background));
        }
        return shape;
    }

    private static Paint paint(Background background) {
        if (background.end() == null) {
            return background.start();
        }
        double radians = Math.toRadians(background.angle());
        double dx = Math.cos(radians) / 2;
        double dy = Math.sin(radians) / 2;
        return new LinearGradient(0.5 - dx, 0.5 - dy, 0.5 + dx, 0.5 + dy, true, CycleMethod.NO_CYCLE,
                List.of(new Stop(0, background.start()), new Stop(1, background.end())));
    }

    private static Node node(Layer layer, int targetSize) {
        return switch (layer) {
            case Glyph glyph -> {
                Shape outline = GlyphOutlines.outline(glyph.literal());
                outline.setFill(glyph.color());
                yield fit(outline, glyph.placement());
            }
            case Form form -> fit(form(form), form.placement());
            case Vector vector -> fitVector(vector);
            case Bitmap bitmap -> {
                int pixels = Math.max(1, (int) Math.round(targetSize * bitmap.placement().size()));
                yield fit(new ImageView(ImageScaler.scaleTowards(bitmap.image(), pixels)), bitmap.placement());
            }
        };
    }

    private static Shape form(Form form) {
        Shape shape = switch (form.kind()) {
            case CIRCLE -> new Circle(50);
            case RING -> Shape.subtract(new Circle(50), new Circle(38));
            case SQUARE -> new Rectangle(100, 100);
            case DIAMOND -> new Polygon(50, 0, 100, 50, 50, 100, 0, 50);
            case TRIANGLE -> new Polygon(50, 0, 100, 90, 0, 90);
        };
        shape.setFill(form.color());
        return shape;
    }

    /** Unlike other layers, SVG files keep the margins given by their view box. */
    private static Node fitVector(Vector vector) {
        SvgDocument document = vector.document();
        return fit(new Group(document.toNode()), new BoundingBox(0, 0, document.width(), document.height()),
                vector.placement());
    }

    /** Scales a node so that its longer side fills the placement, and centers it there. */
    private static Node fit(Node node, Placement placement) {
        return fit(node, node.getBoundsInLocal(), placement);
    }

    private static Node fit(Node node, Bounds bounds, Placement placement) {
        double scale = placement.size() * CANVAS / Math.max(bounds.getWidth(), bounds.getHeight());
        node.getTransforms().addAll(
                Transform.translate(placement.x() * CANVAS - scale * bounds.getCenterX(),
                        placement.y() * CANVAS - scale * bounds.getCenterY()),
                Transform.scale(scale, scale));
        return node;
    }

    static <T> T onFxThread(Supplier<T> work) {
        if (Platform.isFxApplicationThread()) {
            return work.get();
        }
        CompletableFuture<T> result = new CompletableFuture<>();
        Platform.runLater(() -> {
            try {
                result.complete(work.get());
            } catch (Throwable t) {
                result.completeExceptionally(t instanceof CompletionException c && c.getCause() != null ? c.getCause() : t);
            }
        });
        return result.join();
    }
}
