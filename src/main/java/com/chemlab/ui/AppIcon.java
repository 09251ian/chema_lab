package com.chemlab.ui;

import javax.imageio.ImageIO;
import javax.swing.ImageIcon;
import java.awt.Image;
import java.awt.Window;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;

/** The ChemLab application icon, bundled as PNGs of the usual Windows sizes. */
public final class AppIcon {

    private static final int[] SIZES = {16, 24, 32, 48, 64, 128, 256};

    private static List<Image> images;

    private AppIcon() {
    }

    /** Icon sizes for the title bar and taskbar, smallest first. */
    public static synchronized List<Image> images() {
        if (images == null) {
            List<Image> loaded = new ArrayList<>();
            for (int size : SIZES) {
                URL url = AppIcon.class.getResource("/icons/chemlab-" + size + ".png");
                if (url == null) {
                    continue;
                }
                Image image = new ImageIcon(url).getImage();
                if (image != null) {
                    loaded.add(image);
                }
            }
            images = List.copyOf(loaded);
        }
        return images;
    }

    /** Applies the icon to a window; the default icon is kept if the resource is missing. */
    public static void apply(Window window) {
        List<Image> icons = images();
        if (!icons.isEmpty()) {
            window.setIconImages(icons);
        }
    }
}
