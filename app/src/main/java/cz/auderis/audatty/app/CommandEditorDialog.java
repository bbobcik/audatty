package cz.auderis.audatty.app;

import net.miginfocom.swing.MigLayout;

import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.util.function.Consumer;

/**
 * Provides command editor dialog behavior for desktop application code.
 */

final class CommandEditorDialog extends JDialog {

    private static final long serialVersionUID = 1L;

    private final transient Consumer<String> sender;
    private final JTextArea editor;
    private final JButton sendButton;
    private final JButton sendEnterButton;

    CommandEditorDialog(JFrame owner, Consumer<String> sender) {
        super(owner, "Command Editor", false);
        this.sender = sender;
        this.editor = new JTextArea(12, 72);
        this.sendButton = new JButton("Send");
        this.sendEnterButton = new JButton("Send + Enter");

        setDefaultCloseOperation(HIDE_ON_CLOSE);
        setContentPane(contentPane());
        pack();
        setMinimumSize(new Dimension(520, 280));
        setLocationRelativeTo(owner);
    }

    /**
     * Coordinates the content pane helper behavior for the surrounding workflow.
     */
    private JPanel contentPane() {
        editor.setLineWrap(false);
        editor.getDocument()
              .addDocumentListener((SimpleDocumentListener) event -> updateButtons());

        sendButton.addActionListener(event -> {
            final String editorText = editor.getText();
            final String commandText = CommandEditorModel.exact(editorText);
            send(commandText);
        });
        sendEnterButton.addActionListener(event -> {
            final String editorText = editor.getText();
            final String commandText = CommandEditorModel.withEnter(editorText);
            send(commandText);
        });
        JButton clearButton = new JButton("Clear");
        clearButton.addActionListener(event -> editor.setText(""));

        JPanel buttons = new JPanel(new MigLayout("insets 8, fillx", "[grow][][][]", ""));
        buttons.add(clearButton, "skip, right");
        buttons.add(sendButton);
        buttons.add(sendEnterButton);

        JPanel panel = new JPanel(new BorderLayout());
        panel.add(new JScrollPane(editor), BorderLayout.CENTER);
        panel.add(buttons, BorderLayout.SOUTH);
        return panel;
    }

    private void updateButtons() {
        final String editorText = editor.getText();
        boolean canSend = CommandEditorModel.canSend(editorText);
        sendButton.setEnabled(canSend);
        sendEnterButton.setEnabled(canSend);
    }

    /**
     * Coordinates the send helper behavior for the surrounding workflow.
     */
    private void send(String text) {
        if (!CommandEditorModel.canSend(text)) {
            return;
        }
        sender.accept(text);
    }

    void replaceTextAndShow(String text) {
        editor.setText(text == null ? "" : text);
        showDialog();
    }

    void showDialog() {
        updateButtons();
        setVisible(true);
        editor.requestFocusInWindow();
    }

    /**
     * Defines the contract for simple document listener integrations in desktop application code.
     */
    private interface SimpleDocumentListener extends DocumentListener {

        @Override
        default void insertUpdate(DocumentEvent event) {
            update(event);
        }

        void update(DocumentEvent event);

        @Override
        default void removeUpdate(DocumentEvent event) {
            update(event);
        }

        @Override
        default void changedUpdate(DocumentEvent event) {
            update(event);
        }

    }

}
