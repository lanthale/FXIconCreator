package at.itarchitects.fxiconcreator.export;

import at.itarchitects.fxiconcreator.design.DesignRenderer;
import at.itarchitects.fxiconcreator.design.IconDesign;
import at.itarchitects.fxiconcreator.design.PixelImage;
import java.util.HashMap;
import java.util.Map;

/** Renders one design in the requested sizes; each size only once. */
final class IconSource {

    private final IconDesign design;
    private final Map<Integer, PixelImage> cache = new HashMap<>();

    IconSource(IconDesign design) {
        this.design = design;
    }

    IconDesign design() {
        return design;
    }

    PixelImage at(int size) {
        return cache.computeIfAbsent(size, s -> DesignRenderer.render(design, s));
    }
}
