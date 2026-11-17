package cz.auderis.audatty.app;

import cz.auderis.audatty.app.session.TerminalSessionCoordinator;

import net.miginfocom.swing.MigLayout;

import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.BiConsumer;
import java.util.function.Supplier;

/** Keeps a modeless input workflow bound to the session reviewed in its own window. */
final class InputTargetControl extends JPanel {
    private static final long serialVersionUID = 1L;

    private record Binding(ActiveSessionNode session, BooleanSupplier current) {}

    private final JLabel label = new JLabel();
    private transient Supplier<Optional<ActiveSessionNode>> selectedSession;
    private transient Binding binding;
    private transient Runnable stateChanged = () -> {};

    InputTargetControl(Supplier<Optional<ActiveSessionNode>> selectedSession) {
        this(selectedSession, true);
    }

    InputTargetControl(Supplier<Optional<ActiveSessionNode>> selectedSession, boolean allowRetarget) {
        super(new MigLayout("insets 8, fillx", "[grow][]"));
        this.selectedSession = selectedSession;
        label.putClientProperty("html.disable", true);
        add(label, "growx");
        JButton retarget = new JButton("Use Selected Session");
        if (allowRetarget) {
            add(retarget);
            retarget.addActionListener(event -> bind(this.selectedSession.get()));
        }
        bind(selectedSession.get());
    }

    void selectFrom(Supplier<Optional<ActiveSessionNode>> selection, boolean retarget) {
        selectedSession = selection;
        if (retarget) bind(selection.get());
    }

    void bind(Optional<ActiveSessionNode> session) {
        binding = session.map(value -> new Binding(value, value.coordinator.captureInputTarget())).orElse(null);
        refresh();
    }

    void refresh() {
        if (binding == null) {
            label.setText("Target: select a connected session");
        } else {
            ActiveSessionNode session = binding.session();
            label.setText("Target: " + session.targetLabel() + (isCurrent() ? "" : " — disconnected or replaced"));
        }
        label.setToolTipText(label.getText());
        stateChanged.run();
    }

    boolean isCurrent() {
        return binding != null && binding.current().getAsBoolean();
    }

    Optional<ActiveSessionNode> boundSession() {
        return Optional.ofNullable(binding).map(Binding::session);
    }

    void onTargetChanged(Runnable listener) {
        stateChanged = listener;
    }

    void submit(Consumer<TerminalSessionCoordinator> operation) {
        Binding target = binding;
        if (target != null && target.current().getAsBoolean()) {
            operation.accept(target.session().coordinator);
        }
        refresh();
    }

    void review(BiConsumer<TerminalSessionCoordinator, String> operation) {
        refresh();
        Binding target = binding;
        if (target != null && target.current().getAsBoolean()) {
            operation.accept(target.session().coordinator, label.getText());
        }
        refresh();
    }

    BooleanSupplier captureReviewGuard(TerminalSessionCoordinator coordinator) {
        Binding reviewed = binding;
        return () -> reviewed != null && binding == reviewed
                && reviewed.session().coordinator == coordinator && reviewed.current().getAsBoolean();
    }
}
