package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.session.ActiveSessionNode;
import cz.auderis.audatty.app.gui.session.InputTargetControl;

import cz.auderis.audatty.app.session.TerminalSessionCoordinator;
import cz.auderis.audatty.terminal.swing.TerminalPanel;
import javax.swing.SwingUtilities;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

public final class InputTargetFixture {
    public static void submitAcrossRetarget(TerminalPanel first, TerminalSessionCoordinator a,
                                            TerminalPanel second, TerminalSessionCoordinator b,
                                            Consumer<TerminalSessionCoordinator> before,
                                            Consumer<TerminalSessionCoordinator> after) throws Exception {
        var alpha = new ActiveSessionNode("alpha", 1, "Alpha", "", first, a);
        var beta = new ActiveSessionNode("beta", 2, "Beta", "", second, b);
        var selected = new AtomicReference<>(alpha);
        SwingUtilities.invokeAndWait(() -> {
            var target = new InputTargetControl(() -> Optional.of(selected.get()));
            selected.set(beta);
            target.submit(before);
            ((javax.swing.JButton) target.getComponent(1)).doClick(0);
            target.submit(after);
        });
    }
    private InputTargetFixture() {}
}
