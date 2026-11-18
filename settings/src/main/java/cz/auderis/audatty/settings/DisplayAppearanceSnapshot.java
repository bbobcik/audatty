package cz.auderis.audatty.settings;

import java.util.Objects;

/** A complete visual value at one scope, including explicit absent colors and font face. */
public record DisplayAppearanceSnapshot(TerminalVisualPreferences visual, Integer padding) {
    public DisplayAppearanceSnapshot {
        Objects.requireNonNull(visual);
        if (visual.fontFamily() == null || visual.fontFamily().isBlank()
                || visual.fontSize() == null || visual.fontSize() < 1 || visual.theme() == null
                || visual.cursorStyle() == null || visual.fontRenderingMode() == null) {
            throw new IllegalArgumentException("Complete the terminal appearance before saving a display profile.");
        }
        visual = visualsOf(apply(visual, padding, TerminalPreferences.defaults()));
    }

    public static DisplayAppearanceSnapshot capture(TerminalPreferences effective, boolean applicationScope) {
        return new DisplayAppearanceSnapshot(visualsOf(effective), applicationScope ? effective.padding() : null);
    }

    public TerminalPreferences applyTo(TerminalPreferences base) {
        return apply(visual, padding, base);
    }

    private static TerminalVisualPreferences visualsOf(TerminalPreferences source) {
        return new TerminalVisualPreferences(source.fontFamily(), source.fontSize(), source.theme(), source.cursorStyle(),
                source.fontRenderingMode(), source.borderColor(), source.borderSize(), source.tintColor(), source.tintStrength(),
                source.fontFace());
    }

    private static TerminalPreferences apply(TerminalVisualPreferences visual, Integer padding, TerminalPreferences base) {
        return new TerminalPreferences(visual.fontFamily(), visual.fontSize(), visual.theme(), visual.cursorStyle(),
                visual.fontRenderingMode(), base.scrollbackSize(), base.pastePolicy(), visual.borderColor(), visual.borderSize(),
                visual.tintColor(), visual.tintStrength(), base.parserPluginId(), padding == null ? base.padding() : padding,
                visual.fontFace(), base.shellTimeout());
    }
}
