package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.HelpSurfaces;
import cz.auderis.audatty.terminal.core.SudoAskpassSignal;

import javax.swing.*;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;

/** One request-bound desktop prompt; the owner handles vault access and delivery. */
final class SudoRequestDialog extends JDialog {
    private static final long serialVersionUID = 1L;
    record Submission(char[] typed, InputSequenceDialog.Choice selected) {}

    private final JPasswordField input = new JPasswordField(28);
    private final JList<InputSequenceDialog.Choice> choices;
    private final JButton send = new JButton("Send");
    private final JButton cancel = new JButton("Cancel");
    private final JLabel status = new JLabel(" ");
    private final transient Runnable cancelled;
    private final transient Runnable ended;
    private boolean complete;

    SudoRequestDialog(Window owner, String destination, SudoAskpassSignal signal,
                      List<InputSequenceDialog.Choice> entries, Optional<String> preferred,
                      Function<Submission, Boolean> submit, Runnable cancelled, Runnable ended) {
        super(owner, "Desktop Sudo", ModalityType.MODELESS);
        this.cancelled = cancelled;
        this.ended = ended;
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        setResizable(true);
        var details = new JTextArea("Verified SSH: " + destination + "\nReported user: " + signal.user()
                + "\nReported host: " + signal.host() + "\nCommand: "
                + (signal.command().isBlank() ? "Unavailable" : signal.command()));
        details.setEditable(false);
        details.setOpaque(false);
        details.setFont(new JLabel().getFont());
        details.setLineWrap(true);
        details.setWrapStyleWord(true);
        var model = new DefaultListModel<InputSequenceDialog.Choice>();
        entries.forEach(model::addElement);
        choices = new JList<>(model);
        choices.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        preferred.ifPresent(id -> {
            for (int i = 0; i < model.size(); i++) {
                if (id.equals(model.get(i).entry().id())) { choices.setSelectedIndex(i); break; }
            }
        });
        var form = new JPanel(new BorderLayout(6, 6));
        form.add(details, BorderLayout.NORTH);
        var middle = new JPanel(new BorderLayout(6, 6));
        middle.add(new JLabel("Sensitive sequences (suggested for reported user and host)"), BorderLayout.NORTH);
        middle.add(new JScrollPane(choices), BorderLayout.CENTER);
        var typed = new JPanel(new BorderLayout(6, 0));
        typed.add(new JLabel("Or enter sensitive text:"), BorderLayout.WEST);
        typed.add(input, BorderLayout.CENTER);
        middle.add(typed, BorderLayout.SOUTH);
        form.add(middle, BorderLayout.CENTER);
        var bottom = new JPanel(new BorderLayout());
        bottom.add(status, BorderLayout.CENTER);
        var buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        buttons.add(send); buttons.add(cancel);
        bottom.add(buttons, BorderLayout.EAST);
        form.add(bottom, BorderLayout.SOUTH);
        form.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        setContentPane(form);
        HelpSurfaces.attach(this, "sudo.request");
        getRootPane().setDefaultButton(send);
        send.addActionListener(event -> {
            char[] text = input.getPassword();
            try {
                if (text.length == 0 && choices.getSelectedValue() == null) {
                    status.setText("Enter a value or select a sensitive sequence.");
                } else if (Boolean.TRUE.equals(submit.apply(new Submission(text, choices.getSelectedValue())))) {
                    complete = true;
                    closeDialog();
                }
            } finally { Arrays.fill(text, '\0'); }
        });
        cancel.addActionListener(event -> cancelDialog());
        addWindowListener(new WindowAdapter() { @Override public void windowClosing(WindowEvent event) { cancelDialog(); } });
        setPreferredSize(new Dimension(560, 380));
        pack();
        setLocationRelativeTo(owner);
    }

    private void cancelDialog() {
        if (!complete) cancelled.run();
        complete = true;
        closeDialog();
    }

    void requestFinished() {
        if (complete) return;
        complete = true;
        send.setEnabled(false); cancel.setEnabled(false); input.setEnabled(false); choices.setEnabled(false);
        input.setText("");
        status.setText("The sudo request has finished.");
        ended.run();
        var timer = new Timer(1200, event -> dispose());
        timer.setRepeats(false);
        timer.start();
    }

    private void closeDialog() {
        input.setText("");
        ended.run();
        dispose();
    }
}
