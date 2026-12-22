package cz.auderis.audatty.app;

import lombok.extern.slf4j.Slf4j;

import javax.imageio.ImageIO;
import javax.swing.ImageIcon;
import javax.swing.JFrame;
import javax.swing.JLabel;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.RenderingHints;
import java.awt.Taskbar;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.List;
import java.util.Objects;

/** Shared window icons and the on-demand About illustration. */
@Slf4j
public final class AudattyArtwork {
    private static final List<Image> ICONS = List.of(16, 20, 24, 32, 40, 48, 64, 96, 128, 256, 512, 1024)
            .stream().map(size -> load("audatty-" + size + ".png")).filter(Objects::nonNull).toList();

    private AudattyArtwork() {}

    public static List<Image> windowIcons() {
        return ICONS;
    }

    static void install(JFrame frame) {
        frame.setIconImages(ICONS);
        if (!ICONS.isEmpty() && Taskbar.isTaskbarSupported()) {
            Taskbar taskbar = Taskbar.getTaskbar();
            if (taskbar.isSupported(Taskbar.Feature.ICON_IMAGE)) {
                taskbar.setIconImage(ICONS.getLast());
            }
        }
    }

    static JLabel mascot() {
        JLabel label = new JLabel();
        Image mascot = load("audatty-mascot.png");
        if (mascot != null) {
            label.setIcon(new ImageIcon(mascot, "Audatty terminal cat") {
                @Override public int getIconWidth() { return 200; }
                @Override public int getIconHeight() { return 239; }

                @Override
                public void paintIcon(java.awt.Component component, java.awt.Graphics graphics, int x, int y) {
                    Graphics2D g = (Graphics2D) graphics.create();
                    try {
                        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                        g.drawImage(getImage(), x, y, getIconWidth(), getIconHeight(), component);
                    } finally {
                        g.dispose();
                    }
                }
            });
        }
        return label;
    }

    private static Image load(String name) {
        try (var stream = AudattyArtwork.class.getResourceAsStream("media/" + name)) {
            BufferedImage image = stream == null ? null : ImageIO.read(stream);
            if (image != null) {
                return image;
            }
        } catch (IOException ignored) {
            // Missing and unreadable bundled images have the same recovery.
        }
        log.warn("Cannot load Audatty artwork {} (ARTWORK_UNAVAILABLE). Reinstall Audatty to restore it.", name);
        return null;
    }
}
