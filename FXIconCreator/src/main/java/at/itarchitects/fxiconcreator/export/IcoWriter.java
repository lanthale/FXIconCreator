package at.itarchitects.fxiconcreator.export;

import at.itarchitects.fxiconcreator.design.PixelImage;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;

/**
 * Writes Windows .ico files with 32-bit color. As Windows itself does, the 256 px image is stored as
 * PNG and all smaller ones as bitmaps, which every tool can read.
 */
final class IcoWriter {

    private static final int DIRECTORY = 6;
    private static final int ENTRY = 16;
    private static final int BITMAP_HEADER = 40;

    private IcoWriter() {
    }

    static byte[] encode(List<PixelImage> images) {
        List<byte[]> payloads = new ArrayList<>();
        int total = DIRECTORY + ENTRY * images.size();
        for (PixelImage image : images) {
            if (image.size() > 256) {
                throw new IllegalArgumentException("ICO files hold at most 256 px, got " + image.size());
            }
            byte[] payload = image.size() == 256 ? PngCodec.encode(image) : bitmap(image);
            payloads.add(payload);
            total += payload.length;
        }
        ByteBuffer out = ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN);
        out.putShort((short) 0).putShort((short) 1).putShort((short) images.size());
        int offset = DIRECTORY + ENTRY * images.size();
        for (int i = 0; i < images.size(); i++) {
            byte size = (byte) images.get(i).size(); // 256 is stored as 0
            out.put(size).put(size).put((byte) 0).put((byte) 0);
            out.putShort((short) 1).putShort((short) 32);
            out.putInt(payloads.get(i).length).putInt(offset);
            offset += payloads.get(i).length;
        }
        payloads.forEach(out::put);
        return out.array();
    }

    /** A bitmap without file header: pixels bottom-up, followed by a 1-bit transparency mask. */
    private static byte[] bitmap(PixelImage image) {
        int size = image.size();
        int maskRow = (size + 31) / 32 * 4;
        ByteBuffer out = ByteBuffer.allocate(BITMAP_HEADER + size * size * 4 + maskRow * size)
                .order(ByteOrder.LITTLE_ENDIAN);
        out.putInt(BITMAP_HEADER).putInt(size).putInt(size * 2); // height counts image and mask
        out.putShort((short) 1).putShort((short) 32);
        out.putInt(0).putInt(size * size * 4 + maskRow * size).putInt(0).putInt(0).putInt(0).putInt(0);
        for (int y = size - 1; y >= 0; y--) {
            for (int x = 0; x < size; x++) {
                out.putInt(image.argb()[y * size + x]); // little endian: B, G, R, A
            }
        }
        for (int y = size - 1; y >= 0; y--) {
            byte[] row = new byte[maskRow];
            for (int x = 0; x < size; x++) {
                if (image.argb()[y * size + x] >>> 24 == 0) {
                    row[x / 8] |= (byte) (0x80 >> x % 8);
                }
            }
            out.put(row);
        }
        return out.array();
    }
}
