package cz.auderis.audatty.app;

import cz.auderis.audatty.settings.ScopedInputSequences;
import cz.auderis.audatty.terminal.core.SudoAskpassSignal;
import org.junit.jupiter.api.Test;

import javax.swing.SwingUtilities;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class SudoRequestDialogAcceptanceTest {
    private static final SudoAskpassSignal SIGNAL = new SudoAskpassSignal(SudoAskpassSignal.Kind.READY,
            "0123456789abcdef0123456789abcdef", "user", "server", "sudo -i");

    @Test
    void enterSendsTheRememberedSessionSequence() throws Exception {
        var entry = ScopedInputSequences.Entry.sensitive("id", "Saved", "vault-id");
        var choice = new InputSequenceDialog.Choice(new ScopedInputSequences.Effective(
                ScopedInputSequences.Scope.application(), entry), "Application");
        var selected = new AtomicReference<InputSequenceDialog.Choice>();
        var ended = new CountDownLatch(1);
        SwingUtilities.invokeAndWait(() -> {
            var dialog = new SudoRequestDialog(null, "user@host:22", SIGNAL, List.of(choice), Optional.of("id"),
                    submission -> { selected.set(submission.selected()); return true; }, () -> {}, ended::countDown);
            dialog.setVisible(true);
            assertThat(dialog.isResizable()).isTrue();
            dialog.getRootPane().getDefaultButton().doClick();
        });
        assertThat(ended.await(3, TimeUnit.SECONDS)).isTrue();
        assertThat(selected.get()).isEqualTo(choice);
    }

    @Test
    void finishedRequestReleasesInputAndClosesTheDialog() throws Exception {
        var ended = new CountDownLatch(1);
        var closed = new CountDownLatch(1);
        SwingUtilities.invokeAndWait(() -> {
            var dialog = new SudoRequestDialog(null, "user@host:22", SIGNAL, List.of(), Optional.empty(),
                    submission -> false, () -> {}, ended::countDown);
            dialog.addWindowListener(new WindowAdapter() {
                @Override public void windowClosed(WindowEvent event) { closed.countDown(); }
            });
            dialog.setVisible(true);
            dialog.requestFinished();
            assertThat(dialog.getRootPane().getDefaultButton().isEnabled()).isFalse();
        });
        assertThat(ended.await(3, TimeUnit.SECONDS)).isTrue();
        assertThat(closed.await(5, TimeUnit.SECONDS)).isTrue();
    }
}
