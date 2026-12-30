package at.itarchitects.fxiconcreator.design;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import javafx.scene.image.Image;
import javafx.scene.image.PixelFormat;
import javafx.scene.image.WritableImage;
import javafx.scene.paint.Color;

/**
 * An icon as data: a background and the layers on top of it, all on a 1024 x 1024 canvas. Every
 * export size is rendered from this description, so vector content stays sharp.
 */
public record IconDesign(Background background, List<Layer> layers) {

    public static final double CANVAS = 1024;
    /** Leaves the margin that is usual for app icons. */
    private static final double SYMBOL_SIZE = 0.62;
    private static final Color DARK = Color.web("#24262c");

    public IconDesign {
        layers = List.copyOf(layers);
    }

    public enum BackgroundShape {
        NONE, SQUARE, ROUNDED, CIRCLE
    }

    /**
     * @param end second gradient color, or null for a plain background
     * @param angle gradient direction in degrees, 0 = left to right, 90 = top to bottom
     */
    public record Background(BackgroundShape shape, Color start, Color end, double angle) {

        public static final Background NONE = new Background(BackgroundShape.NONE, Color.TRANSPARENT, null, 90);

        public static Background plain(BackgroundShape shape, Color color) {
            return new Background(shape, color, null, 90);
        }

        public Background withShape(BackgroundShape newShape) {
            return new Background(newShape, start, end, angle);
        }
    }

    /** Position and size are fractions of the canvas; x and y name the center. */
    public record Placement(double x, double y, double size) {

        public static final Placement CENTER = new Placement(0.5, 0.5, 0.6);
        public static final Placement FULL = new Placement(0.5, 0.5, 1);
    }

    public sealed interface Layer permits Glyph, Vector, Bitmap {

        Placement placement();
    }

    /** A symbol from one of the icon fonts, e.g. {@code mdi2r-rocket}. */
    public record Glyph(String literal, Color color, Placement placement) implements Layer {
    }

    /** An imported SVG document. */
    public record Vector(SvgDocument document, Placement placement) implements Layer {
    }

    /** A PNG. This is the only layer that has to be scaled. It is cut to the shape of the background, if there is one. */
    public record Bitmap(Image image, Placement placement) implements Layer {
    }

    public static IconDesign ofGlyph(String literal, Color color, Color backgroundColor) {
        Background background = backgroundColor == null
                ? Background.NONE : Background.plain(BackgroundShape.SQUARE, backgroundColor);
        double size = backgroundColor == null ? 0.9 : 0.7;
        return new IconDesign(background, List.of(new Glyph(literal, color, new Placement(0.5, 0.5, size))));
    }

    public static IconDesign ofImage(Image image) {
        return new IconDesign(Background.NONE, List.of(new Bitmap(image, Placement.FULL)));
    }

    /**
     * A picture that fills the whole canvas and gets its outline from the app.
     *
     * @param shape anything but NONE
     */
    public static IconDesign ofPicture(Image image, BackgroundShape shape) {
        Color edge = image.getPixelReader().getColor(0, (int) image.getHeight() / 2);
        return new IconDesign(Background.plain(shape, edge), List.of(new Bitmap(image, Placement.FULL)));
    }

    /**
     * A symbol on a background of the app.
     *
     * @param drawing the symbol in white on black
     * @param color for everything that is white, or null for the one that is easy to see
     * @param parts colors of the parts that are not white; the drawing only comes close to them
     */
    public static IconDesign ofSymbol(Image drawing, Background background, Color color, Collection<Color> parts) {
        Color main = color != null ? color : contrast(Color.WHITE, background.start()) < 2 ? DARK : Color.WHITE;
        return new IconDesign(background, List.of(new Bitmap(cutOut(drawing, main, parts), new Placement(0.5, 0.5, SYMBOL_SIZE))));
    }

    /** Turns black into transparent and removes the margins, so all symbols get the same size. */
    private static Image cutOut(Image drawing, Color main, Collection<Color> parts) {
        int width = (int) drawing.getWidth();
        int height = (int) drawing.getHeight();
        int[] pixels = new int[width * height];
        drawing.getPixelReader().getPixels(0, 0, width, height, PixelFormat.getIntArgbInstance(), pixels, 0, width);
        int left = width;
        int right = -1;
        int top = height;
        int bottom = -1;
        for (int i = 0; i < pixels.length; i++) {
            int p = pixels[i];
            double gray = (0.2126 * (p >> 16 & 255) + 0.7152 * (p >> 8 & 255) + 0.0722 * (p & 255)) / 255;
            // Black and white are never quite pure in a drawing.
            int alpha = (int) Math.round(255 * Math.clamp((gray - 0.4) / 0.45, 0, 1));
            Color color = main;
            if (!parts.isEmpty()) {
                Color drawn = Color.rgb(p >> 16 & 255, p >> 8 & 255, p & 255);
                if (drawn.getSaturation() > 0.25 && drawn.getBrightness() > 0.2) {
                    color = parts.stream().min(Comparator.comparingDouble(c -> hueDistance(c, drawn))).orElseThrow();
                    alpha = (int) Math.round(255 * Math.clamp((drawn.getBrightness() - 0.2) / 0.3, 0, 1));
                }
            }
            pixels[i] = alpha << 24 | rgb(color);
            if (alpha >= 128) {
                left = Math.min(left, i % width);
                right = Math.max(right, i % width);
                top = Math.min(top, i / width);
                bottom = Math.max(bottom, i / width);
            }
        }
        if (right < 0) { // nothing there
            left = top = 0;
            right = width - 1;
            bottom = height - 1;
        }
        int side = Math.max(right - left, bottom - top) + 3; // with the soft edge
        int x0 = (left + right + 1 - side) / 2;
        int y0 = (top + bottom + 1 - side) / 2;
        int[] cut = new int[side * side];
        for (int y = Math.max(0, -y0); y < Math.min(side, height - y0); y++) {
            for (int x = Math.max(0, -x0); x < Math.min(side, width - x0); x++) {
                cut[y * side + x] = pixels[(y + y0) * width + x + x0];
            }
        }
        WritableImage result = new WritableImage(side, side);
        result.getPixelWriter().setPixels(0, 0, side, side, PixelFormat.getIntArgbInstance(), cut, 0, side);
        return result;
    }

    private static double hueDistance(Color a, Color b) {
        double distance = Math.abs(a.getHue() - b.getHue());
        return Math.min(distance, 360 - distance);
    }

    private static int rgb(Color c) {
        return (int) Math.round(c.getRed() * 255) << 16 | (int) Math.round(c.getGreen() * 255) << 8
                | (int) Math.round(c.getBlue() * 255);
    }

    /** Fails with an IllegalArgumentException if the SVG document is unusable. */
    public static IconDesign ofSvg(String svg) {
        SvgDocument document = DesignRenderer.onFxThread(() -> SvgDocument.parse(svg));
        return new IconDesign(Background.NONE, List.of(new Vector(document, Placement.FULL)));
    }

    /** False as soon as a bitmap is involved: such a design cannot be written as SVG. */
    public boolean isVector() {
        return layers.stream().noneMatch(Bitmap.class::isInstance);
    }

    public IconDesign withBackground(Background newBackground) {
        return new IconDesign(newBackground, layers);
    }

    public IconDesign withoutBackground() {
        return withBackground(Background.NONE);
    }

    /** All glyphs in one color, as needed for symbolic icons. */
    public IconDesign monochrome(Color color) {
        List<Layer> result = new ArrayList<>();
        for (Layer layer : layers) {
            result.add(switch (layer) {
                case Glyph g -> new Glyph(g.literal(), color, g.placement());
                case Vector v -> v;
                case Bitmap b -> b;
            });
        }
        return new IconDesign(background, result);
    }

    /** True if {@link #monochrome} can recolor every layer. */
    public boolean isRecolorable() {
        return !layers.isEmpty() && layers.stream().allMatch(Glyph.class::isInstance);
    }

    /**
     * The symbol alone, readable on a dark surface. Dark symbols turn white because the background
     * that made them visible is gone.
     */
    public IconDesign forDarkSurface() {
        boolean tooDark = isRecolorable() && layers.stream().allMatch(l -> luminance(l) < 0.35);
        return (tooDark ? monochrome(Color.WHITE) : this).withoutBackground();
    }

    private static double luminance(Layer layer) {
        return switch (layer) {
            case Glyph g -> luminance(g.color());
            case Vector v -> 1;
            case Bitmap b -> 1;
        };
    }

    /** Relative luminance as defined by WCAG, 0 = black, 1 = white. */
    public static double luminance(Color c) {
        return 0.2126 * linear(c.getRed()) + 0.7152 * linear(c.getGreen()) + 0.0722 * linear(c.getBlue());
    }

    private static double linear(double channel) {
        return channel <= 0.04045 ? channel / 12.92 : Math.pow((channel + 0.055) / 1.055, 2.4);
    }

    /** WCAG contrast ratio, 1 to 21. */
    public static double contrast(Color a, Color b) {
        double la = luminance(a);
        double lb = luminance(b);
        return (Math.max(la, lb) + 0.05) / (Math.min(la, lb) + 0.05);
    }
}
