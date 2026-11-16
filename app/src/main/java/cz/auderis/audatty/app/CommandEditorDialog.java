package cz.auderis.audatty.app;

import java.awt.Font;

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

    CommandEditorDialog(JFrame owner, InputTargetControl target) {
        super(owner, "Command Editor", false);
        this.target = target;
        this.editor = new SnippetEditor("Command text", 12, 72, true);
        this.sendButton = new JButton("Send");
        this.sendEnterButton = new JButton("Send + Enter");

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
        buttons.add(sendButton);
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
        target.submit(coordinator -> coordinator.submitEditorText(text, enter));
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

    void setFixedWidthFont(Font font) {
        editor.setFixedWidthFont(font);
    }

    void refreshTarget() {
        if (isShowing()) target.refresh();
    }

}
