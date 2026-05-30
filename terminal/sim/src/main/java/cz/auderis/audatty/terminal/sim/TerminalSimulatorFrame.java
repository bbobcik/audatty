package cz.auderis.audatty.terminal.sim;

import cz.auderis.audatty.terminal.core.TerminalScreen;
import cz.auderis.audatty.terminal.core.TerminalSize;
import cz.auderis.audatty.terminal.swing.TerminalInputEncoder;
import cz.auderis.audatty.terminal.swing.TerminalPanel;
import net.miginfocom.swing.MigLayout;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.WindowConstants;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.nio.charset.StandardCharsets;

/**
 * Provides terminal simulator frame behavior for terminal simulation code.
 */

public final class TerminalSimulatorFrame extends JFrame {

    private static final long serialVersionUID = 1L;

    private final transient TerminalPanel terminalPanel;
    private final transient TerminalScenarioRecorder recorder;
    private final transient TerminalScenarioTextDecoder decoder;
    private final transient TerminalInputEncoder inputEncoder;
    private final transient TerminalMouseEncoder mouseEncoder;
    private final JTextArea serverOutputArea;
    private final JTextField directKeyboardEntry;
    private final JTextArea clientOutputArea;
    private final JTextArea diagnosticsArea;
    private final JCheckBox captureMouse;

    /**
     * Coordinates the terminal simulator frame helper behavior for the surrounding workflow.
     */
    public TerminalSimulatorFrame() {
        super("Audatty Terminal Simulator");
        final TerminalSize defaultTerminalSize = new TerminalSize(80, 24);
        final TerminalScreen terminalScreen = new TerminalScreen(defaultTerminalSize, 1_000);
        this.terminalPanel = new TerminalPanel(terminalScreen);
        this.recorder = new TerminalScenarioRecorder();
        this.decoder = new TerminalScenarioTextDecoder();
        this.inputEncoder = new TerminalInputEncoder();
        this.mouseEncoder = new TerminalMouseEncoder();
        this.serverOutputArea = new JTextArea("\\e[31mred\\e[0m\\n", 6, 40);
        this.directKeyboardEntry = new JTextField();
        this.clientOutputArea = new JTextArea(8, 40);
        this.diagnosticsArea = new JTextArea(10, 40);
        this.captureMouse = new JCheckBox("Capture mouse on terminal view and send to client-to-server stream");
        this.clientOutputArea.setEditable(false);
        this.diagnosticsArea.setEditable(false);
        setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        setContentPane(contentPane());
        setMinimumSize(new Dimension(1100, 720));
        installDirectKeyboardEntry();
        installMouseCapture();
        terminalPanel.addInputListener(bytes -> {
            recordClientInput(bytes, "terminal-panel");
        });
        terminalPanel.addSizeListener(size -> {
            recorder.recordResize(size);
            refreshDiagnostics();
        });
        refreshDiagnostics();
        pack();
    }

    /**
     * Coordinates the content pane helper behavior for the surrounding workflow.
     */
    private JPanel contentPane() {
        JPanel panel = new JPanel(new MigLayout("fill, insets 12", "[grow][420!]", "[][grow]"));
        panel.add(new JLabel("Terminal viewport: server-to-client bytes render here; local keyboard/mouse bytes are captured on the right."), "span 2, growx, wrap");
        panel.add(wrap("Rendered terminal", terminalPanel), "grow, push");
        panel.add(controlPanel(), "grow, push, wrap");
        return panel;
    }

    /**
     * Coordinates the control panel helper behavior for the surrounding workflow.
     */
    private JPanel controlPanel() {
        JPanel panel = new JPanel(new MigLayout("fill, insets 0", "[grow]", "[][grow][][grow][][grow]"));
        panel.add(new JLabel("Server-to-client scripted output (rendered into terminal)"), "wrap");
        panel.add(new JScrollPane(serverOutputArea), "grow, pushy, wrap");
        panel.add(sendButton(), "split 3");
        panel.add(sendTextButton());
        panel.add(exportButton(), "wrap");
        panel.add(new JLabel("Direct keyboard entry -> client-to-server byte stream (not rendered unless looped back by a test)"), "wrap");
        panel.add(directKeyboardEntry, "growx, wrap");
        panel.add(captureMouse, "wrap");
        panel.add(new JLabel("Client-to-server output stream"), "wrap");
        panel.add(new JScrollPane(clientOutputArea), "grow, pushy, wrap");
        panel.add(new JLabel("Capture and screen diagnostics"), "wrap");
        panel.add(new JScrollPane(diagnosticsArea), "grow, pushy");
        return panel;
    }

    /**
     * Coordinates the wrap helper behavior for the surrounding workflow.
     */
    private JPanel wrap(String title, java.awt.Component component) {
        JPanel panel = new JPanel(new BorderLayout());
        panel.setBorder(BorderFactory.createTitledBorder(title));
        panel.add(component, BorderLayout.CENTER);
        return panel;
    }

    private JButton sendButton() {
        JButton button = new JButton("Send Escaped");
        button.addActionListener(event -> sendEscapedInput());
        return button;
    }

    private JButton sendTextButton() {
        JButton button = new JButton("Send Text");
        button.addActionListener(event -> sendRawInput());
        return button;
    }

    private JButton exportButton() {
        JButton button = new JButton("Export Capture");
        button.addActionListener(event -> diagnosticsArea.setText(recorder.export(terminalPanel.screen())));
        return button;
    }

    /**
     * Coordinates the send escaped input helper behavior for the surrounding workflow.
     */
    private void sendEscapedInput() {
        final String serverOutputText = serverOutputArea.getText();
        byte[] bytes = decoder.decode(serverOutputText);
        terminalPanel.acceptOutput(bytes);
        recorder.recordServerOutput(bytes, "escaped");
        refreshDiagnostics();
    }

    /**
     * Coordinates the send raw input helper behavior for the surrounding workflow.
     */
    private void sendRawInput() {
        byte[] bytes = serverOutputArea.getText()
                                       .getBytes(StandardCharsets.UTF_8);
        terminalPanel.acceptOutput(bytes);
        recorder.recordServerOutput(bytes, "raw");
        refreshDiagnostics();
    }

    private void installDirectKeyboardEntry() {
        directKeyboardEntry.addKeyListener(new KeyAdapter() {

            /**
             * {@inheritDoc}
             */
            @Override
            public void keyPressed(KeyEvent event) {
                inputEncoder.encode(event)
                            .ifPresent(bytes -> {
                                recordClientInput(bytes, "keyboard");
                                event.consume();
                            });
            }

            /**
             * {@inheritDoc}
             */
            @Override
            public void keyTyped(KeyEvent event) {
                inputEncoder.encode(event)
                            .ifPresent(bytes -> {
                                recordClientInput(bytes, "keyboard");
                                event.consume();
                            });
            }
        });
    }

    private void installMouseCapture() {
        MouseAdapter adapter = new MouseAdapter() {

            /**
             * {@inheritDoc}
             */
            @Override
            public void mousePressed(MouseEvent event) {
                if (captureMouse.isSelected()) {
                    recordClientInput(mouseEncoder.encodePress(terminalPanel, event, terminalPanel.screen()
                                                                                                  .size()), "mouse-press");
                }
            }

            /**
             * {@inheritDoc}
             */
            @Override
            public void mouseReleased(MouseEvent event) {
                if (captureMouse.isSelected()) {
                    recordClientInput(mouseEncoder.encodeRelease(terminalPanel, event, terminalPanel.screen()
                                                                                                    .size()), "mouse-release");
                }
            }

            /**
             * {@inheritDoc}
             */
            @Override
            public void mouseWheelMoved(MouseWheelEvent event) {
                if (captureMouse.isSelected()) {
                    recordClientInput(mouseEncoder.encodeWheel(terminalPanel, event, terminalPanel.screen()
                                                                                                  .size()), "mouse-wheel");
                }
            }
        };
        terminalPanel.addMouseListener(adapter);
        terminalPanel.addMouseWheelListener(adapter);
    }

    private void recordClientInput(byte[] bytes, String source) {
        recorder.recordClientInput(bytes);
        clientOutputArea.append(source + " hex=" + java.util.HexFormat.of()
                                                                      .formatHex(bytes) + '\n');
        clientOutputArea.setCaretPosition(clientOutputArea.getDocument()
                                                          .getLength());
        refreshDiagnostics();
    }

    private void refreshDiagnostics() {
        diagnosticsArea.setText(recorder.export(terminalPanel.screen()));
        diagnosticsArea.setCaretPosition(0);
    }
}
