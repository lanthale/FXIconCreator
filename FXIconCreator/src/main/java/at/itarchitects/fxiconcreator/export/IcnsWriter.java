package at.itarchitects.fxiconcreator.export;

import at.itarchitects.fxiconcreator.design.PixelImage;
import com.github.gino0631.icns.IcnsBuilder;
import com.github.gino0631.icns.IcnsIcons;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.IntFunction;

/** Writes the same set of images as Apple's iconutil: 16 to 512 points, each in 1x and 2x. */
final class IcnsWriter {

    private static final Map<String, Integer> PNG_TYPES = new LinkedHashMap<>();

    static {
        PNG_TYPES.put("ic11", 32); // 16 pt @2x
        PNG_TYPES.put("ic12", 64); // 32 pt @2x
        PNG_TYPES.put("ic07", 128);
        PNG_TYPES.put("ic13", 256); // 128 pt @2x
        PNG_TYPES.put("ic08", 256);
        PNG_TYPES.put("ic14", 512); // 256 pt @2x
        PNG_TYPES.put("ic09", 512);
        PNG_TYPES.put("ic10", 1024); // 512 pt @2x
    }

    private IcnsWriter() {
    }

    static void write(IntFunction<PixelImage> images, Path target) throws IOException {
        try (IcnsBuilder builder = IcnsBuilder.getInstance()) {
            // macOS does not reliably show PNG data in the two smallest 1x types.
            builder.add("ic04", new ByteArrayInputStream(argb(images.apply(16))));
            builder.add("ic05", new ByteArrayInputStream(argb(images.apply(32))));
            for (Map.Entry<String, Integer> type : PNG_TYPES.entrySet()) {
                builder.add(type.getKey(), new ByteArrayInputStream(PngCodec.encode(images.apply(type.getValue()))));
            }
            try (IcnsIcons icons = builder.build(); OutputStream out = Files.newOutputStream(target)) {
                icons.writeTo(out);
            }
        }
    }

    private static byte[] argb(PixelImage image) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.writeBytes("ARGB".getBytes(StandardCharsets.US_ASCII));
        for (int shift = 24; shift >= 0; shift -= 8) {
            byte[] channel = new byte[image.argb().length];
            for (int i = 0; i < channel.length; i++) {
                channel[i] = (byte) (image.argb()[i] >> shift);
            }
            out.writeBytes(runLengthEncode(channel));
        }
        return out.toByteArray();
    }

    /** Control byte below 128: n + 1 literal bytes follow. Otherwise: repeat the next byte n - 125 times. */
    static byte[] runLengthEncode(byte[] data) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int literalStart = 0;
        int i = 0;
        while (i < data.length) {
            int run = 1;
            while (i + run < data.length && run < 130 && data[i + run] == data[i]) {
                run++;
            }
            if (run >= 3) {
                writeLiterals(out, data, literalStart, i);
                out.write(run + 125);
                out.write(data[i]);
                i += run;
                literalStart = i;
            } else {
                i += run;
            }
        }
        writeLiterals(out, data, literalStart, data.length);
        return out.toByteArray();
    }

    private static void writeLiterals(ByteArrayOutputStream out, byte[] data, int from, int to) {
        while (from < to) {
            int count = Math.min(128, to - from);
            out.write(count - 1);
            out.write(data, from, count);
            from += count;
        }
    }
}
