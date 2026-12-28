package at.itarchitects.fxiconcreator.ai;

/**
 * A picture from the image model.
 *
 * @param png the file as the model wrote it
 * @param description what the picture shows, including later changes
 * @param size width and height in pixels
 */
public record Drawing(byte[] png, String description, Style style, long seed, int size) {

    /** Large enough to judge a proposal, and four times faster than the full size. */
    public static final int DRAFT = 512;
    public static final int FULL = 1024;

    public enum Style {
        ILLUSTRATION("Digital illustration of %s. A single large centered subject, soft gradients, vivid colors,"
                + " smooth rounded shapes."),
        FLAT("Flat vector illustration of %s. One single bold, simple, large centered symbol with clean geometric"
                + " shapes and few colors, no shadow.");

        /** The words "app icon" would make the model draw rounded corners, which the app adds itself. */
        private static final String BACKGROUND = " The background is one plain color that fills the entire picture"
                + " right into all four corners. No text, no border, no frame.";
        private final String prompt;

        Style(String prompt) {
            this.prompt = prompt;
        }

        String prompt(String description) {
            return prompt.replace("%s", description) + BACKGROUND;
        }
    }

    public boolean isDraft() {
        return size < FULL;
    }
}
