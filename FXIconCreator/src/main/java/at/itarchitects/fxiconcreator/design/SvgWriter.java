package at.itarchitects.fxiconcreator.design;

import at.itarchitects.fxiconcreator.design.IconDesign.Background;
import java.util.Locale;
import javafx.geometry.Point2D;
import javafx.scene.paint.Color;
import javafx.scene.shape.ClosePath;
import javafx.scene.shape.CubicCurveTo;
import javafx.scene.shape.FillRule;
import javafx.scene.shape.LineTo;
import javafx.scene.shape.MoveTo;
import javafx.scene.shape.Path;
import javafx.scene.shape.PathElement;
import javafx.scene.shape.QuadCurveTo;
import javafx.scene.shape.Rectangle;
import javafx.scene.shape.Shape;
import javafx.scene.transform.Transform;

/**
 * Writes the few SVG elements a design needs. FXSVGImage, which reads SVG files here, can write them as
 * well, but version 1.9.1 loses translations and distorts gradients.
 */
final class SvgWriter {

    private final StringBuilder out = new StringBuilder();
    private final double scale;

    /** @param size width and height of the SVG in pixels */
    SvgWriter(int size) {
        scale = size / IconDesign.CANVAS;
        out.append(String.format(Locale.ROOT,
                "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"%1$d\" height=\"%1$d\" viewBox=\"0 0 %1$d %1$d\">%n", size));
    }

    void background(Background background, double cornerRadius) {
        String fill = fill(background.start());
        if (background.end() != null) {
            double radians = Math.toRadians(background.angle());
            double dx = Math.cos(radians) / 2;
            double dy = Math.sin(radians) / 2;
            out.append("  <linearGradient id=\"fxic-background\" x1=\"").append(number(0.5 - dx))
                    .append("\" y1=\"").append(number(0.5 - dy)).append("\" x2=\"").append(number(0.5 + dx))
                    .append("\" y2=\"").append(number(0.5 + dy)).append("\"><stop offset=\"0\" ")
                    .append(color("stop", background.start())).append("/><stop offset=\"1\" ")
                    .append(color("stop", background.end())).append("/></linearGradient>\n");
            fill = "fill=\"url(#fxic-background)\"";
        }
        String side = number(IconDesign.CANVAS * scale);
        String half = number(IconDesign.CANVAS * scale / 2);
        switch (background.shape()) {
            case NONE -> {
            }
            case CIRCLE -> out.append("  <circle cx=\"").append(half).append("\" cy=\"").append(half)
                    .append("\" r=\"").append(half).append("\" ").append(fill).append("/>\n");
            case SQUARE, ROUNDED -> {
                out.append("  <rect width=\"").append(side).append("\" height=\"").append(side).append("\" ");
                if (background.shape() == IconDesign.BackgroundShape.ROUNDED) {
                    String radius = number(cornerRadius * scale);
                    out.append("rx=\"").append(radius).append("\" ry=\"").append(radius).append("\" ");
                }
                out.append(fill).append("/>\n");
            }
        }
    }

    void shape(Shape shape) {
        Path path = shape instanceof Path p ? p : (Path) Shape.subtract(shape, new Rectangle(0, 0));
        // Shape.subtract already applies the transforms of the shape.
        Transform transform = path == shape ? shape.getLocalToParentTransform() : Transform.translate(0, 0);
        out.append("  <path ").append(fill((Color) shape.getFill()));
        if (path.getFillRule() == FillRule.EVEN_ODD) {
            out.append(" fill-rule=\"evenodd\"");
        }
        out.append(" d=\"");
        for (PathElement element : path.getElements()) {
            switch (element) {
                case MoveTo m -> command('M', transform, m.getX(), m.getY());
                case LineTo l -> command('L', transform, l.getX(), l.getY());
                case QuadCurveTo q -> command('Q', transform, q.getControlX(), q.getControlY(), q.getX(), q.getY());
                case CubicCurveTo c -> command('C', transform, c.getControlX1(), c.getControlY1(),
                        c.getControlX2(), c.getControlY2(), c.getX(), c.getY());
                case ClosePath c -> out.append('Z');
                default -> throw new IllegalStateException("Unexpected path element " + element);
            }
        }
        out.append("\"/>\n");
    }

    void document(SvgDocument document, Transform transform) {
        Point2D origin = transform.transform(0, 0);
        out.append("  ").append(document.nested(origin.getX() * scale, origin.getY() * scale, transform.getMxx() * scale))
                .append('\n');
    }

    @Override
    public String toString() {
        return out + "</svg>\n";
    }

    private void command(char name, Transform transform, double... coordinates) {
        out.append(name);
        for (int i = 0; i < coordinates.length; i += 2) {
            Point2D p = transform.transform(coordinates[i], coordinates[i + 1]);
            out.append(i == 0 ? "" : " ").append(number(p.getX() * scale)).append(' ').append(number(p.getY() * scale));
        }
    }

    private static String fill(Color color) {
        return color("fill", color).replace("fill-color", "fill");
    }

    private static String color(String property, Color color) {
        String text = String.format(Locale.ROOT, "%s-color=\"#%02x%02x%02x\"", property, Math.round(color.getRed() * 255),
                Math.round(color.getGreen() * 255), Math.round(color.getBlue() * 255));
        return color.isOpaque() ? text : text + " " + property + "-opacity=\"" + number(color.getOpacity()) + "\"";
    }

    private static String number(double value) {
        String text = String.format(Locale.ROOT, "%.3f", value).replaceAll("\\.?0+$", "");
        return text.equals("-0") || text.isEmpty() ? "0" : text;
    }
}
