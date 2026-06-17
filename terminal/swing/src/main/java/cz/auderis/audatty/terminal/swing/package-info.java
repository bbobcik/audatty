/**
 * Swing presentation, input, and user-interaction layer for the terminal core.
 * <p>
 * The central class is {@link cz.auderis.audatty.terminal.swing.TerminalPanel}.
 * It owns a {@link cz.auderis.audatty.terminal.core.TerminalScreen}, wires a
 * parser plugin, repaints terminal output, converts keyboard, mouse, and paste
 * gestures into byte streams, tracks selection and hyperlinks, and exposes
 * listeners used by the surrounding application.
 * {@link cz.auderis.audatty.terminal.swing.TerminalScreenPainter} is package
 * private because it is the panel's rendering helper rather than an application
 * service.
 * <p>
 * Input-related classes are best read next:
 * {@link cz.auderis.audatty.terminal.swing.TerminalInputEncoder} maps Swing key
 * events to UTF-8 and xterm-compatible escape sequences,
 * {@link cz.auderis.audatty.terminal.swing.TerminalMouseEncoder} maps mouse
 * events to SGR mouse reports, and
 * {@link cz.auderis.audatty.terminal.swing.TerminalInputListener} receives the
 * resulting bytes.
 * Paste handling is split between inspection results from terminal core and
 * Swing policy contracts such as
 * {@link cz.auderis.audatty.terminal.swing.TerminalPastePolicyEvaluator},
 * {@link cz.auderis.audatty.terminal.swing.TerminalPasteReviewer},
 * {@link cz.auderis.audatty.terminal.swing.TerminalPasteConfirmation}, and
 * {@link cz.auderis.audatty.terminal.swing.TerminalPasteActivityListener}.
 * <p>
 * The remaining records and enums describe UI configuration or observations:
 * theme, preferences, cursor style, font rendering, terminal points, hyperlink
 * activations, paste decisions, paste activity, and presentation-keystroke
 * display mode.
 * {@link cz.auderis.audatty.terminal.swing.TerminalSwingModule} is the Guice
 * binding point for this module.
 */
package cz.auderis.audatty.terminal.swing;

