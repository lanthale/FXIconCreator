package at.itarchitects.fxiconcreator.design;

/** Square ARGB pixels (not premultiplied), independent of any UI toolkit. */
public record PixelImage(int size, int[] argb) {

    public PixelImage {
        if (argb.length != size * size) {
            throw new IllegalArgumentException("expected " + size * size + " pixels, got " + argb.length);
        }
    }

    /** Composites the image onto a solid color. App Store icons must not have an alpha channel. */
    public PixelImage flattenedOn(int rgb) {
        int[] out = new int[argb.length];
        for (int i = 0; i < out.length; i++) {
            int p = argb[i];
            int a = p >>> 24;
            out[i] = 0xFF000000
                    | blend(p >> 16, rgb >> 16, a) << 16
                    | blend(p >> 8, rgb >> 8, a) << 8
                    | blend(p, rgb, a);
        }
        return new PixelImage(size, out);
    }

    /** Luminance only, as expected for the tinted appearance on iOS and macOS. */
    public PixelImage grayscale() {
        int[] out = new int[argb.length];
        for (int i = 0; i < out.length; i++) {
            int p = argb[i];
            int y = (int) Math.round(0.2126 * (p >> 16 & 255) + 0.7152 * (p >> 8 & 255) + 0.0722 * (p & 255));
            out[i] = p & 0xFF000000 | y << 16 | y << 8 | y;
        }
        return new PixelImage(size, out);
    }

    /** The image centered on a larger transparent canvas. */
    public PixelImage centeredOn(int canvas) {
        int[] out = new int[canvas * canvas];
        int offset = (canvas - size) / 2;
        for (int y = 0; y < size; y++) {
            System.arraycopy(argb, y * size, out, (y + offset) * canvas + offset, size);
        }
        return new PixelImage(canvas, out);
    }

    /** Side of the smallest centered square that holds everything but soft shadows. At least 1. */
    public int visibleExtent() {
        int extent = 1;
        for (int i = 0; i < argb.length; i++) {
            if (argb[i] >>> 24 >= 128) {
                int x = Math.abs(2 * (i % size) + 1 - size) + 1;
                int y = Math.abs(2 * (i / size) + 1 - size) + 1;
                extent = Math.max(extent, Math.max(x, y));
            }
        }
        return extent;
    }

    private static int blend(int top, int bottom, int alpha) {
        return ((top & 255) * alpha + (bottom & 255) * (255 - alpha) + 127) / 255;
    }
}
