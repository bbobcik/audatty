package cz.auderis.audatty.app.gui;

import net.miginfocom.swing.MigLayout;

/**
 * Provides shared MigLayout definitions for recurring Audatty GUI forms.
 */
public final class GuiLayouts {

    public static final String FORM_INSETS = "insets 16 18 16 18, fillx";
    public static final String FORM_COLUMNS = "[left]12[0:pref:390,grow,fill]";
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
