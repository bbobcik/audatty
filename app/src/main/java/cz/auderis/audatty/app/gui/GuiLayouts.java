package cz.auderis.audatty.app.gui;

import javax.swing.JComponent;
import java.awt.Window;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import net.miginfocom.swing.MigLayout;

/**
 * Provides shared MigLayout definitions for recurring Audatty GUI forms.
 */
public final class GuiLayouts {

    public static final String FORM_INSETS = "insets 16 18 16 18, fillx, hidemode 3, gapy 8";
    public static final String FORM_COLUMNS = "[left]12[0:pref,grow,fill]";
    public static final String FORM_COLUMNS_WITH_TRAILING_ACTION = FORM_COLUMNS + "8[]";
    public static final String INLINE_FIELD_INSETS = "insets 0, fillx";
    public static final String INLINE_FIELD_COLUMNS = "[grow][]";

    public static final String COMPACT_INSETS = "insets 12 16, fillx, hidemode 3";
    public static final String ACTION_ROW = "insets 8 16, fillx, hidemode 3";
    public static final String STACKED_CHOICES = "insets 0, wrap 1, hidemode 3";

    /** Short task forms can grow wide without stretching numeric fields. */
    public static MigLayout compactForm() {
        return new MigLayout(COMPACT_INSETS, "[left]12[0,grow,fill]", "");
    }

    public static void followVisibility(JComponent field, JComponent... companions) {
        Runnable update = () -> {
            for (var companion : companions) companion.setVisible(field.isVisible());
        };
        field.addComponentListener(new ComponentAdapter() {
            @Override public void componentShown(ComponentEvent event) { update.run(); }
            @Override public void componentHidden(ComponentEvent event) { update.run(); }
        });
        update.run();
    }

    /** Size a scrollable editor to content within the current monitor work area. */
    public static void packEditor(Window window, int width, int height) {
        window.pack();
        var config = window.getGraphicsConfiguration();
        var bounds = config.getBounds();
        var insets = window.getToolkit().getScreenInsets(config);
        int availableWidth = bounds.width - insets.left - insets.right;
        int availableHeight = bounds.height - insets.top - insets.bottom;
        double scale = javax.swing.UIManager.getFont("Label.font").getSize2D() / 12.0;
        window.setSize(Math.min(availableWidth, preferred(window.getWidth(), width, scale)),
                Math.min(availableHeight, preferred(window.getHeight(), height, scale)));
    }

    private static int preferred(int content, int base, double scale) {
        int initial = (int) Math.round(base * Math.max(1, scale));
        return Math.clamp(content, initial, initial + initial / 3);
    }

    private GuiLayouts() {
    }

    /**
     * Creates the standard two-column settings form layout.
     */
    public static MigLayout settingsForm() {
        return new MigLayout(FORM_INSETS, FORM_COLUMNS, "");
    }

    /**
     * Creates the standard settings form layout with an additional trailing action column.
     */
    public static MigLayout settingsFormWithTrailingAction() {
        return new MigLayout(FORM_INSETS, FORM_COLUMNS_WITH_TRAILING_ACTION, "");
    }

    /**
     * Creates a settings form using custom columns while retaining the standard insets.
     */
    public static MigLayout settingsForm(String columns) {
        return new MigLayout(FORM_INSETS, columns, "");
    }

    /**
     * Creates the compact inline field layout used by browse and chooser controls.
     */
    public static MigLayout inlineField() {
        return new MigLayout(INLINE_FIELD_INSETS, INLINE_FIELD_COLUMNS, "");
    }
}
