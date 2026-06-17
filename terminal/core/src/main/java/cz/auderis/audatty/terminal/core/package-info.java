/**
 * Terminal protocol model and parser primitives that are independent of Swing,
 * SSH transport, persistence, and MCP integration.
 * <p>
 * Start with {@link cz.auderis.audatty.terminal.core.TerminalScreen}, which is
 * the mutable terminal model consumed by renderers and tests.
 * The screen stores its visible cells in {@link cz.auderis.audatty.terminal.core.TerminalBuffer},
 * tracks cursor, style, alternate-screen, scrollback, mouse, paste, focus, and
 * synchronized-output modes, and exposes VT-style operations such as cursor
 * movement, erasing, scrolling, and resizing.
 * {@link cz.auderis.audatty.terminal.core.TerminalCell},
 * {@link cz.auderis.audatty.terminal.core.TerminalTextStyle},
 * {@link cz.auderis.audatty.terminal.core.TerminalColor},
 * {@link cz.auderis.audatty.terminal.core.TerminalCursor}, and
 * {@link cz.auderis.audatty.terminal.core.TerminalSize} are the small value
 * objects that make up that state.
 * <p>
 * Read {@link cz.auderis.audatty.terminal.core.TerminalParser} after the screen.
 * It accepts UTF-8 terminal output, recognizes printable text, C0 controls,
 * ESC, CSI, and selected string controls, then mutates the screen.
 * The parser also emits {@link cz.auderis.audatty.terminal.core.TerminalOperation}
 * objects for presentation mirrors and
 * {@link cz.auderis.audatty.terminal.core.TerminalSemanticEvent} objects for
 * higher-level terminal facts such as hyperlinks, current-directory reports,
 * clipboard requests, shell-integration markers, mode changes, and parser
 * limits.
 * {@link cz.auderis.audatty.terminal.core.TerminalParserPlugin} and
 * {@link cz.auderis.audatty.terminal.core.TerminalParserPluginRegistry} keep
 * parser creation injectable without making this module depend on application
 * assembly.
 * <p>
 * The remaining enums describe protocol state that other modules may observe
 * without depending on parser internals: cursor shape, mouse tracking mode,
 * operation type, semantic-event type, and string-control kind.
 * Paste inspection lives in the {@code paste} subpackage because it is a
 * terminal-core concern used before Swing decides how to present or emit paste
 * input.
 */
package cz.auderis.audatty.terminal.core;

