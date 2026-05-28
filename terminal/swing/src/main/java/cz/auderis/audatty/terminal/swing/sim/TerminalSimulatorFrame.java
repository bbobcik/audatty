package cz.auderis.audatty.terminal.swing.sim;

import cz.auderis.audatty.terminal.core.TerminalScreen;
import cz.auderis.audatty.terminal.core.TerminalSize;
import cz.auderis.audatty.terminal.swing.TerminalPanel;
import net.miginfocom.swing.MigLayout;

import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.WindowConstants;
import java.awt.Dimension;
import java.nio.charset.StandardCharsets;

public final class TerminalSimulatorFrame extends JFrame {

    private static final long serialVersionUID = 1L;

    private final transient TerminalPanel terminalPanel;
    private final transient TerminalScenarioRecorder recorder;
    private final transient TerminalScenarioTextDecoder decoder;
    private final JTextArea inputArea;
    private final JTextArea diagnosticsArea;

    public TerminalSimulatorFrame() {
        super("Audatty Terminal Simulator");
        this.terminalPanel = new TerminalPanel(new TerminalScreen(new TerminalSize(80, 24), 1_000));
        this.recorder = new TerminalScenarioRecorder();
        this.decoder = new TerminalScenarioTextDecoder();
        this.inputArea = new JTextArea("\\e[31mred\\e[0m\\n", 4, 40);
        this.diagnosticsArea = new JTextArea(12, 40);
        this.diagnosticsArea.setEditable(false);
        setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        setContentPane(contentPane());
        setMinimumSize(new Dimension(900, 600));
        terminalPanel.addInputListener(bytes -> {
            recorder.recordClientInput(bytes);
            refreshDiagnostics();
        });
        terminalPanel.addSizeListener(size -> {
            recorder.recordResize(size);
            refreshDiagnostics();
        });
        refreshDiagnostics();
        pack();
    }

    private JPanel contentPane() {
        JPanel panel = new JPanel(new MigLayout("fill, insets 8", "[grow][360!]", "[grow][][180!]"));
        panel.add(terminalPanel, "grow, push, span 1 3");
        panel.add(new JScrollPane(inputArea), "growx, wrap");
        panel.add(sendButton(), "split 3");
        panel.add(sendTextButton());
        panel.add(exportButton(), "wrap");
        panel.add(new JScrollPane(diagnosticsArea), "grow");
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

    private void sendEscapedInput() {
        byte[] bytes = decoder.decode(inputArea.getText());
        terminalPanel.acceptOutput(bytes);
        recorder.recordServerOutput(bytes, "escaped");
        refreshDiagnostics();
    }

    private void sendRawInput() {
        byte[] bytes = inputArea.getText().getBytes(StandardCharsets.UTF_8);
        terminalPanel.acceptOutput(bytes);
        recorder.recordServerOutput(bytes, "raw");
        refreshDiagnostics();
    }

    private void refreshDiagnostics() {
        diagnosticsArea.setText(recorder.export(terminalPanel.screen()));
        diagnosticsArea.setCaretPosition(0);
    }
}
