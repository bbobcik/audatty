package cz.auderis.audatty.settings;

/** Normal logical bounds relative to the usable origin of the saved display. */
public record WindowPlacement(String displayId, int x, int y, int width, int height, boolean maximized) {
    public WindowPlacement {
        displayId = displayId == null ? "" : displayId;
    }

    public boolean hasUsableSize() {
        return width > 0 && height > 0;
    }
}
