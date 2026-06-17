/**
 * Paste-inspection contracts and default rules for terminal input safety.
 * <p>
 * This package deliberately contains no Swing dialogs, SSH session objects, MCP
 * gates, or settings persistence.
 * It analyzes text before it is sent to a terminal and reports structured
 * findings that a user interface or policy layer can turn into confirmation,
 * cancellation, line-by-line paste, newline stripping, or command-editor flows.
 * <p>
 * Start with {@link cz.auderis.audatty.terminal.core.paste.TerminalPasteInspector},
 * the small service contract.
 * {@link cz.auderis.audatty.terminal.core.paste.GenericTerminalPasteInspector}
 * is the built-in implementation and currently detects multiline input,
 * trailing line breaks that can execute a command, non-printing control
 * characters, and bidirectional text controls.
 * Results are represented by
 * {@link cz.auderis.audatty.terminal.core.paste.PasteInspectionResult},
 * {@link cz.auderis.audatty.terminal.core.paste.PasteInspectionFinding},
 * {@link cz.auderis.audatty.terminal.core.paste.PasteInspectionRange},
 * {@link cz.auderis.audatty.terminal.core.paste.PasteInspectionSeverity}, and
 * {@link cz.auderis.audatty.terminal.core.paste.PasteInspectionAction}.
 * {@link cz.auderis.audatty.terminal.core.paste.TerminalPasteInspectorRegistry}
 * groups inspectors for dependency injection and extension points.
 */
package cz.auderis.audatty.terminal.core.paste;

