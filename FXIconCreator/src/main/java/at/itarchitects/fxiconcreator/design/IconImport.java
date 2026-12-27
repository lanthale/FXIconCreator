package at.itarchitects.fxiconcreator.design;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.CharacterCodingException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.concurrent.CompletionException;
import javafx.scene.image.Image;

/** Loads a PNG or SVG file as a design. */
public final class IconImport {

    public static final int MIN_SIZE = 512;
    public static final int RECOMMENDED_SIZE = 1024;

    public enum Problem {
        UNSUPPORTED, UNREADABLE, NOT_SQUARE, TOO_SMALL
    }

    public static final class ImportException extends Exception {

        private static final long serialVersionUID = 1L;
        private final Problem problem;

        ImportException(Problem problem, String detail) {
            super(detail);
            this.problem = problem;
        }

        public Problem problem() {
            return problem;
        }
    }

    /** @param upscaled true if the largest exports (1024 px) have to be enlarged */
    public record Result(IconDesign design, boolean upscaled) {
    }

    private IconImport() {
    }

    public static boolean isSupported(Path file) {
        String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
        return name.endsWith(".png") || name.endsWith(".svg");
    }

    public static Result load(Path file) throws IOException, ImportException {
        String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
        if (name.endsWith(".svg")) {
            try {
                return new Result(IconDesign.ofSvg(Files.readString(file)), false);
            } catch (CharacterCodingException | IllegalArgumentException | CompletionException e) {
                throw new ImportException(Problem.UNREADABLE, e.getMessage());
            }
        }
        if (!name.endsWith(".png")) {
            throw new ImportException(Problem.UNSUPPORTED, name);
        }
        Image image;
        try (InputStream in = Files.newInputStream(file)) {
            image = new Image(in);
        }
        if (image.isError()) {
            throw new ImportException(Problem.UNREADABLE, String.valueOf(image.getException()));
        }
        int width = (int) image.getWidth();
        int height = (int) image.getHeight();
        if (width != height) {
            throw new ImportException(Problem.NOT_SQUARE, width + " x " + height);
        }
        if (width < MIN_SIZE) {
            throw new ImportException(Problem.TOO_SMALL, width + " x " + height);
        }
        return new Result(IconDesign.ofImage(image), width < RECOMMENDED_SIZE);
    }
}
