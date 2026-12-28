package at.itarchitects.fxiconcreator.export;

import ar.com.hjg.pngj.ImageInfo;
import ar.com.hjg.pngj.ImageLineByte;
import ar.com.hjg.pngj.PngWriter;
import at.itarchitects.fxiconcreator.design.PixelImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

public final class PngCodec {

    private PngCodec() {
    }

    public static byte[] encode(PixelImage image) {
        return encode(image, true);
    }

    /** @param alpha false writes RGB; the image must be opaque then */
    static byte[] encode(PixelImage image, boolean alpha) {
        int size = image.size();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        PngWriter writer = new PngWriter(out, new ImageInfo(size, size, 8, alpha));
        writer.getPixelsWriter().setDeflaterCompLevel(6); // 9 takes far longer for drawings and saves next to nothing
        ImageLineByte line = new ImageLineByte(writer.imgInfo);
        byte[] row = line.getScanlineByte();
        for (int y = 0; y < size; y++) {
            int i = 0;
            for (int x = 0; x < size; x++) {
                int p = image.argb()[y * size + x];
                row[i++] = (byte) (p >> 16);
                row[i++] = (byte) (p >> 8);
                row[i++] = (byte) p;
                if (alpha) {
                    row[i++] = (byte) (p >>> 24);
                }
            }
            writer.writeRow(line);
        }
        writer.end();
        return out.toByteArray();
    }

    static void write(PixelImage image, Path target) throws IOException {
        Files.createDirectories(target.getParent());
        Files.write(target, encode(image));
    }
}
