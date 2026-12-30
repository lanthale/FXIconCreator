package at.itarchitects.fxiconcreator.design;

import at.itarchitects.fxiconcreator.design.IconDesign.Background;
import at.itarchitects.fxiconcreator.design.IconDesign.BackgroundShape;
import javafx.scene.paint.Color;

/** Calm gradients on which a white symbol is easy to see. */
public enum Palette {
    BLUE("#3f86c6", "#1f4f86"),
    TEAL("#3d8fa3", "#1f5468"),
    GREEN("#3c9a72", "#1d6048"),
    PURPLE("#8a6cc9", "#53398f"),
    RED("#cf5f58", "#8f2d38"),
    ORANGE("#d9813f", "#a94c22"),
    GRAPHITE("#50545e", "#1d1f24");

    private final Color top;
    private final Color bottom;

    Palette(String top, String bottom) {
        this.top = Color.web(top);
        this.bottom = Color.web(bottom);
    }

    public Background background(BackgroundShape shape) {
        return new Background(shape, top, bottom, 90);
    }
}
