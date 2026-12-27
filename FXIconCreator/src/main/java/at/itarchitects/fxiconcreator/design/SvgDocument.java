package at.itarchitects.fxiconcreator.design;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javafx.geometry.Bounds;
import javafx.scene.Node;
import org.girod.javafx.svgimage.SVGLoader;

/**
 * An imported SVG file whose root element has been normalized to {@code viewBox="0 0 width height"}.
 * That way it keeps the margins its author intended and can be nested unchanged into another SVG.
 */
record SvgDocument(double width, double height, String attributes, String body) {

    private static final Pattern ROOT = Pattern.compile("<svg\\b((?:[^>\"']|\"[^\"]*\"|'[^']*')*?)(/?)>", Pattern.DOTALL);
    private static final Pattern ATTRIBUTE = Pattern.compile("([\\w:.-]+)\\s*=\\s*(\"[^\"]*\"|'[^']*')");
    private static final Pattern NUMBER = Pattern.compile("^\\s*([0-9]*\\.?[0-9]+(?:[eE][-+]?[0-9]+)?)\\s*(px)?\\s*$");

    private static final Pattern GRADIENT = Pattern.compile(
            "<(linearGradient|radialGradient)\\b((?:[^>\"']|\"[^\"]*\"|'[^']*')*?)(/?)>", Pattern.DOTALL);
    private static final Pattern FRACTION = Pattern.compile("[\"']\\s*(-?[0-9]*\\.?[0-9]+)\\s*[\"']");
    private static final Set<String> POSITIONS = Set.of("x1", "y1", "x2", "y2", "cx", "cy", "r", "fx", "fy");

    /** Fails with an IllegalArgumentException if the document is unusable. FX thread only. */
    static SvgDocument parse(String svg) {
        Matcher root = ROOT.matcher(svg);
        int end = svg.lastIndexOf("</svg>");
        if (!root.find() || !root.group(2).isEmpty() || end < root.end()) {
            throw new IllegalArgumentException("This is not an SVG file");
        }
        StringBuilder others = new StringBuilder();
        double width = 0;
        double height = 0;
        double[] box = null;
        Matcher attribute = ATTRIBUTE.matcher(root.group(1));
        while (attribute.find()) {
            String value = attribute.group(2).substring(1, attribute.group(2).length() - 1);
            switch (attribute.group(1)) {
                case "width" -> width = number(value);
                case "height" -> height = number(value);
                case "viewBox" -> box = box(value);
                case "x", "y", "preserveAspectRatio", "version", "id", "xmlns" -> {
                }
                default -> others.append(' ').append(attribute.group());
            }
        }
        String body = svg.substring(root.end(), end);
        if (box == null && width > 0 && height > 0) {
            box = new double[]{0, 0, width, height};
        }
        if (box == null) {
            Bounds drawn = new SvgDocument(100, 100, others.toString(), body).toNode().getBoundsInLocal();
            box = new double[]{drawn.getMinX(), drawn.getMinY(), drawn.getWidth(), drawn.getHeight()};
        }
        if (box[0] != 0 || box[1] != 0) {
            body = String.format(Locale.ROOT, "<g transform=\"translate(%s %s)\">%s</g>", -box[0], -box[1], body);
        }
        SvgDocument document = new SvgDocument(box[2], box[3], others.toString(), body);
        document.toNode();
        return document;
    }

    /** The drawing in view box coordinates. FX thread only. */
    Node toNode() {
        try {
            Node node = SVGLoader.load(withPercentGradients(toXml()));
            Bounds bounds = node == null ? null : node.getBoundsInLocal();
            if (bounds == null || bounds.getWidth() <= 0 || bounds.getHeight() <= 0) {
                throw new IllegalArgumentException("The SVG file contains nothing that can be drawn");
            }
            return node;
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("The SVG file could not be read: " + e.getMessage(), e);
        }
    }

    /**
     * The drawing as a group at the given place of a surrounding SVG. A nested svg element would be more
     * obvious, but FXSVGImage misplaces those when it reads the file again.
     */
    String nested(double x, double y, double scale) {
        return String.format(Locale.ROOT, "<g transform=\"translate(%.4f %.4f) scale(%.6f)\"%s>%s</g>",
                x, y, scale, attributes, body);
    }

    private String toXml() {
        return String.format(Locale.ROOT,
                "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"%1$s\" height=\"%2$s\" viewBox=\"0 0 %1$s %2$s\"%3$s>%4$s</svg>",
                width, height, attributes, body);
    }

    /**
     * SVG gradients are measured in fractions of the shape by default. FXSVGImage only understands that
     * if they are written as percentages, and takes plain numbers for pixels.
     */
    static String withPercentGradients(String svg) {
        return GRADIENT.matcher(svg).replaceAll(match -> {
            String tag = match.group();
            if (tag.contains("userSpaceOnUse")) {
                return Matcher.quoteReplacement(tag);
            }
            StringBuilder result = new StringBuilder("<" + match.group(1));
            boolean positioned = tag.contains("href");
            Matcher attribute = ATTRIBUTE.matcher(match.group(2));
            while (attribute.find()) {
                String name = attribute.group(1);
                String value = attribute.group(2);
                if (name.equals("gradientUnits")) {
                    continue;
                }
                Matcher number = FRACTION.matcher(value);
                if (POSITIONS.contains(name)) {
                    positioned = true;
                    if (number.matches()) {
                        value = "\"" + Double.parseDouble(number.group(1)) * 100 + "%\"";
                    }
                }
                result.append(' ').append(name).append('=').append(value);
            }
            if (!positioned && match.group(1).equals("linearGradient")) {
                result.append(" x1=\"0%\" y1=\"0%\" x2=\"100%\" y2=\"0%\"");
            }
            return Matcher.quoteReplacement(result.append(match.group(3)).append('>').toString());
        });
    }

    private static double number(String text) {
        Matcher matcher = NUMBER.matcher(text);
        return matcher.matches() ? Double.parseDouble(matcher.group(1)) : 0;
    }

    private static double[] box(String text) {
        String[] parts = text.strip().split("[\\s,]+");
        if (parts.length != 4) {
            return null;
        }
        try {
            double[] box = new double[4];
            for (int i = 0; i < 4; i++) {
                box[i] = Double.parseDouble(parts[i]);
            }
            return box[2] > 0 && box[3] > 0 ? box : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
