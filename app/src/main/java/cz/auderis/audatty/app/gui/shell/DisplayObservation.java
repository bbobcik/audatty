package cz.auderis.audatty.app.gui.shell;

import cz.auderis.audatty.settings.DisplayAppearanceProfile.DisplayId;

import java.awt.Dimension;
import java.awt.Rectangle;
import java.util.Optional;

public record DisplayObservation(String screenKey, Rectangle logicalBounds, String label, int pixelWidth,
                                 int pixelHeight, double scaleX, double scaleY, Optional<Dimension> physicalMillimetres,
                                 Optional<DisplayId> identity) {
    public DisplayObservation {
        logicalBounds = new Rectangle(logicalBounds);
        physicalMillimetres = physicalMillimetres.map(Dimension::new);
    }

    @Override public Rectangle logicalBounds() { return new Rectangle(logicalBounds); }
    @Override public Optional<Dimension> physicalMillimetres() { return physicalMillimetres.map(Dimension::new); }
}
