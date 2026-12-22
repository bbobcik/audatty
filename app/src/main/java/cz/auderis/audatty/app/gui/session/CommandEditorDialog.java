package cz.auderis.audatty.app.gui.session;

import cz.auderis.audatty.app.gui.HelpSurfaces;
import cz.auderis.audatty.app.gui.editor.SnippetEditor;

import cz.auderis.audatty.mcp.api.McpStagedCommand;
import net.miginfocom.swing.MigLayout;

import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JPanel;
import java.awt.BorderLayout;
import java.awt.Font;
import java.awt.Window;
import java.util.concurrent.CompletionStage;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Provides command editor dialog behavior for desktop application code.
 */

public final class CommandEditorDialog extends JDialog {

    private static final long serialVersionUID = 1L;

    private final InputTargetControl target;
    private final SnippetEditor editor;
    private final JButton sendButton;
    private final JButton sendEnterButton;

    private final transient Function<String, McpStagedCommand.Result> submitProposal;
    private final transient Supplier<CompletionStage<McpStagedCommand.Result>> delivery;
    private final transient BooleanSupplier snippetAttempt;
    private boolean proposalConsumed;
    private final javax.swing.JLabel feedback = new javax.swing.JLabel();

    public CommandEditorDialog(Window owner, InputTargetControl target) {
        this(owner, target, null, null, null);
    }

    public CommandEditorDialog(Window owner, InputTargetControl target, BooleanSupplier snippetAttempt) {
        this(owner, target, null, null, snippetAttempt);
    }

    public CommandEditorDialog(Window owner, InputTargetControl target,
                        Function<String, McpStagedCommand.Result> submitProposal,
                        Supplier<CompletionStage<McpStagedCommand.Result>> delivery) {
        this(owner, target, submitProposal, delivery, null);
    }

    private CommandEditorDialog(Window owner, InputTargetControl target,
                        Function<String, McpStagedCommand.Result> submitProposal,
                        Supplier<CompletionStage<McpStagedCommand.Result>> delivery, BooleanSupplier snippetAttempt) {
        super(owner, submitProposal == null ? "Command Editor" : "Review Agent Command");
        this.submitProposal = submitProposal;
        this.delivery = delivery;
        this.snippetAttempt = snippetAttempt;
        this.target = target;
        this.editor = new SnippetEditor("Command text", 12, 72, true);
        this.sendButton = new JButton("Send");
        this.sendEnterButton = new JButton(submitProposal == null ? "Send + Enter" : "Run Reviewed Command");

        setDefaultCloseOperation(HIDE_ON_CLOSE);
        setContentPane(contentPane());
        HelpSurfaces.attach(this, "session.editor");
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
        boolean canSend = !proposalConsumed && target.isCurrent() && CommandEditorModel.canSend(editorText);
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
        if (snippetAttempt != null) {
            target.submit(coordinator -> coordinator.submitSnippetText(text, enter, snippetAttempt));
        } else if (submitProposal == null) {
            target.submit(coordinator -> coordinator.submitEditorText(text, enter));
        } else {
            var result = submitProposal.apply(text);
            proposalConsumed = result.status() != McpStagedCommand.Status.UNAVAILABLE;
            updateButtons();
            displayDisposition(result);
            if (result.status() == McpStagedCommand.Status.QUEUED) {
                delivery.get().thenAccept(finalResult -> javax.swing.SwingUtilities.invokeLater(() -> {
                    if (isDisplayable()) displayDisposition(finalResult);
                }));
            }
        }
    }

    private void displayDisposition(McpStagedCommand.Result result) {
        feedback.setText(switch (result.status()) {
            case SUBMITTED -> "Command sent.";
            case QUEUED -> "Queued for SSH delivery…";
            default -> result.guidance();
        });
        feedback.setToolTipText(feedback.getText());
    }

    public void replaceTextAndShow(String text) {
        editor.load(text);
        showDialog();
    }

    public void showDialog() {
        target.refresh();
        setVisible(true);
        editor.textArea().requestFocusInWindow();
    }

    public void setFixedWidthFont(Font font) {
        editor.setFixedWidthFont(font);
    }

    public void refreshTarget() {
        if (isShowing()) target.refresh();
    }

}
