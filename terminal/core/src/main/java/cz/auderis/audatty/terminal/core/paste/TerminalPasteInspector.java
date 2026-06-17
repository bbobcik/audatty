package cz.auderis.audatty.terminal.core.paste;

/**
 * Service that inspects paste text before the text is emitted to a terminal.
 * <p>
 * Implementations should be deterministic, local, and free of UI side effects.
 * They return structured findings and suggested actions; Swing or application
 * policy decides how those findings are presented to the user.
 */

public interface TerminalPasteInspector {

    /**
     * Returns the stable id used to select this inspector from settings or
     * registries.
     *
     * @return inspector id
     */
    String id();

    /**
     * Inspects text that is about to be pasted.
     *
     * @param text paste text; implementations should treat {@code null} like no
     *             text unless they document stricter behavior
     * @return structured inspection result
     */
    PasteInspectionResult inspect(String text);

}
