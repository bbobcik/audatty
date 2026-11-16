package cz.auderis.audatty.app;

import net.miginfocom.swing.MigLayout;

import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JPanel;
import java.awt.BorderLayout;

/**
 * Provides command editor dialog behavior for desktop application code.
 */

final class CommandEditorDialog extends JDialog {

    private static final long serialVersionUID = 1L;

    private final InputTargetControl target;
    private final SnippetEditor editor;
    private final JButton sendButton;
    private final JButton sendEnterButton;

    private final transient java.util.function.Function<String, cz.auderis.audatty.mcp.api.McpStagedCommand.Result> submitProposal;
    private final javax.swing.JLabel feedback = new javax.swing.JLabel();

    CommandEditorDialog(JFrame owner, InputTargetControl target) {
        this(owner, target, null);
    }

    CommandEditorDialog(JFrame owner, InputTargetControl target,
                        java.util.function.Function<String, cz.auderis.audatty.mcp.api.McpStagedCommand.Result> submitProposal) {
        super(owner, submitProposal == null ? "Command Editor" : "Review Agent Command", false);
        this.submitProposal = submitProposal;
        this.target = target;
        this.editor = new SnippetEditor("Command text", 12, 72, true);
        this.sendButton = new JButton("Send");
        this.sendEnterButton = new JButton(submitProposal == null ? "Send + Enter" : "Run Reviewed Command");

        setDefaultCloseOperation(HIDE_ON_CLOSE);
        setContentPane(contentPane());
        target.onTargetChanged(this::updateButtons);
        pack();
        setLocationRelativeTo(owner);
    }

    /**
     * Coordinates the content pane helper behavior for the surrounding workflow.
     */
    private JPanel contentPane() {
        editor.onChange(this::updateButtons);

        sendButton.addActionListener(event -> send(false));
        sendEnterButton.addActionListener(event -> send(true));
        JButton clearButton = new JButton("Clear");
        clearButton.addActionListener(event -> editor.textArea().setText(""));

        JPanel buttons = new JPanel(new MigLayout("insets 8, fillx", "[grow][][][]", ""));
        buttons.add(clearButton, "skip, right");
        if (submitProposal == null) buttons.add(sendButton);
        if (submitProposal != null) buttons.add(feedback);
        buttons.add(sendEnterButton);

        JPanel panel = new JPanel(new BorderLayout());
        panel.add(target, BorderLayout.NORTH);
        panel.add(editor, BorderLayout.CENTER);
        panel.add(buttons, BorderLayout.SOUTH);
        return panel;
    }

    private void updateButtons() {
        final String editorText = editor.text();
        boolean canSend = target.isCurrent() && CommandEditorModel.canSend(editorText);
        sendButton.setEnabled(canSend);
        sendEnterButton.setEnabled(canSend);
    }

    /**
     * Coordinates the send helper behavior for the surrounding workflow.
     */
    private void send(boolean enter) {
        String text = editor.text();
        if (!CommandEditorModel.canSend(text)) {
            return;
        }
        if (submitProposal == null) {
            target.submit(coordinator -> coordinator.submitEditorText(text, enter));
        } else {
            var result = submitProposal.apply(text);
            feedback.setText(result.guidance().isBlank() ? result.status().name() : result.guidance());
        }
    }

    void replaceTextAndShow(String text) {
        editor.load(text);
        showDialog();
    }

    void showDialog() {
        target.refresh();
        setVisible(true);
        editor.textArea().requestFocusInWindow();
    }

    void refreshTarget() {
        if (isShowing()) target.refresh();
    }

}
