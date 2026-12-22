package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.HelpSurfaces;
import cz.auderis.audatty.app.diagnostics.OperationDiagnostics;

import cz.auderis.audatty.app.gui.dialog.ResizableFileChooser;
import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import cz.auderis.audatty.app.gui.GuiLayouts;
import cz.auderis.audatty.ssh.SshKeyEnrollmentService;
import cz.auderis.audatty.ssh.SshKeyEnrollmentService.Destination;
import cz.auderis.audatty.ssh.SshKeyEnrollmentService.Review;
import lombok.extern.slf4j.Slf4j;

import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.SwingWorker;
import javax.swing.WindowConstants;
import java.awt.BorderLayout;
import java.awt.Dialog;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;

/** Local public-key handoff and explicit selected-key login verification. */
@Slf4j
final class KeyEnrollmentDialog {

    private final SshKeyEnrollmentService service;
    private final Destination destination;
    private final JDialog dialog;
    private final JTextArea publicLine = new JTextArea(4, 42);
    private final JLabel status = new JLabel("Choose an existing key or create a new Ed25519 key.");
    private final JLabel fingerprint = new JLabel();
    private final JButton select = new JButton("Choose Private Key…");
    private final JButton generate = new JButton("Generate Key…");
    private final JButton verify = new JButton("Verify Login");
    private final JButton close = new JButton("Close");
    private SwingWorker<?, ?> worker;
    private Review review;

    KeyEnrollmentDialog(JFrame owner, Destination destination, SshKeyEnrollmentService service) {
        this.service = service;
        this.destination = destination;
        dialog = new JDialog(owner, "SSH key enrollment", Dialog.ModalityType.APPLICATION_MODAL);
        dialog.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        dialog.addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent event) { close(); }
        });
        select.addActionListener(event -> choose(false));
        generate.addActionListener(event -> choose(true));
        verify.addActionListener(event -> verifyLogin());
        close.addActionListener(event -> close());
        verify.setEnabled(false);

        var body = new JPanel(GuiLayouts.settingsForm());
        var target = new JTextArea(destination.account() + " at " + destination.host() + "  ·  SSH port " + destination.port(), 2, 42);
        configureText(target);
        body.add(target, "span, growx, wrap");
        body.add(select, "span, split 2");
        body.add(generate, "wrap");
        body.add(fingerprint, "span, growx, wrap");

        configureText(publicLine);
        publicLine.getAccessibleContext().setAccessibleName("Public key line");
        body.add(new JScrollPane(publicLine), "span, grow, wrap");
        var handoff = new JTextArea("""
                Give the public key to the server administrator or use the account's approved enrollment process.
                Audatty can verify login after installation. Keep the existing access until verification succeeds.
                """.strip(), 4, 42);
        configureText(handoff);
        body.add(handoff, "span, growx, wrap");
        body.add(status, "span, growx, wrap");
        body.add(verify, "span, split 2, right");
        body.add(close);
        dialog.add(body, BorderLayout.CENTER);
        dialog.getRootPane().setDefaultButton(close);
        HelpSurfaces.attach(dialog, "ssh.key-enrollment");
        dialog.pack();
        dialog.setLocationRelativeTo(owner);
    }

    void show() {
        dialog.setVisible(true);
    }

    private void choose(boolean create) {
        if (create) {
            int choice = ResizableOptionPane.showOptionDialog(dialog,
                    "Create an Ed25519 key in an owner-only local file. The key will have no passphrase.",
                    "Generate SSH key", JOptionPane.DEFAULT_OPTION, JOptionPane.WARNING_MESSAGE,
                    null, new String[]{"Cancel", "Choose File…"}, "Cancel");
            if (choice != 1) {
                return;
            }
        }
        var chooser = new ResizableFileChooser();
        chooser.setDialogTitle(create ? "Create protected OpenSSH private key" : "Choose an existing private key");
        int result = create ? chooser.showSaveDialog(dialog) : chooser.showOpenDialog(dialog);
        if (result != JFileChooser.APPROVE_OPTION) {
            return;
        }
        var file = chooser.getSelectedFile().toPath();
        review = null;
        publicLine.setText("");
        fingerprint.setText("");
        execute(create ? "Creating local key…" : "Reading local key…",
                () -> create ? service.generate(destination, file) : service.select(destination, file),
                this::showReview,
                create ? "Choose a new file name in a private, writable directory and try Generate Key again."
                        : "Choose a readable private key file containing one supported identity and try again.");
    }

    private void showReview(Review selected) {
        review = selected;
        fingerprint.setText(review.publicKey().keyType() + "  " + review.publicKey().fingerprint());
        publicLine.setText(review.publicKey().authorizedKeyLine());
        publicLine.setCaretPosition(0);
        status.setText("Public key ready for handoff.");
    }

    private void verifyLogin() {
        var selected = review;
        if (selected != null) {
            execute("Checking a fresh login with this key…", () -> service.verify(selected),
                    binding -> status.setText("Verified this key on the pinned SSH host."),
                    "Login could not be verified. Check the saved host pin and confirm the public key was installed for this SSH account, then select Verify Login again.");
        }
    }

    private <T> void execute(String pending, Callable<T> action, Consumer<T> success, String failure) {
        status.setText(pending);
        select.setEnabled(false);
        generate.setEnabled(false);
        verify.setEnabled(false);
        worker = new SwingWorker<T, Void>() {
            @Override protected T doInBackground() throws Exception {
                return action.call();
            }

            @Override protected void done() {
                if (isCancelled() || !dialog.isShowing()) {
                    return;
                }
                try {
                    success.accept(get());
                } catch (ExecutionException unavailable) {
                    status.setText(OperationDiagnostics.forFailure(log, "SSH key enrollment", unavailable, failure));
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    status.setText("Operation interrupted.");
                } finally {
                    worker = null;
                    select.setEnabled(true);
                    generate.setEnabled(true);
                    verify.setEnabled(review != null);
                }
            }
        };
        worker.execute();
    }

    private void close() {
        if (worker != null) {
            worker.cancel(true);
        }
        dialog.dispose();
    }

    private static void configureText(JTextArea text) {
        text.setEditable(false);
        text.setLineWrap(true);
        text.setWrapStyleWord(true);
        text.setOpaque(false);
    }
}
