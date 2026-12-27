package at.itarchitects.fxiconcreator.design;

import javafx.scene.SnapshotParameters;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.image.WritableImage;
import javafx.scene.paint.Color;

/**
 * Halves an image until one last smooth scaling step is left. Bilinear filtering only looks at four
 * neighbors, so going from 1024 to 16 pixels in one step would drop most of the picture.
 */
final class ImageScaler {

    private ImageScaler() {
    }

    /** Returns an image that is less than twice as large as the target. FX thread only. */
    static Image scaleTowards(Image image, int target) {
        Image current = image;
        while (current.getWidth() >= 2 * target && current.getWidth() >= 2) {
            current = half(current);
        }
        return current;
    }

    private static Image half(Image image) {
        int width = Math.max(1, (int) image.getWidth() / 2);
        int height = Math.max(1, (int) image.getHeight() / 2);
        ImageView view = new ImageView(image);
        view.setFitWidth(width);
        view.setFitHeight(height);
        view.setSmooth(true);
        SnapshotParameters parameters = new SnapshotParameters();
        parameters.setFill(Color.TRANSPARENT);
        return view.snapshot(parameters, new WritableImage(width, height));
    }
}
