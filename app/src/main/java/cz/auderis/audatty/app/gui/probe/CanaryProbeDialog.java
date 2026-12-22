package cz.auderis.audatty.app.gui.probe;

import cz.auderis.audatty.app.gui.HelpSurfaces;
import cz.auderis.audatty.app.gui.connection.ConnectionInventory;
import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import cz.auderis.audatty.ssh.SshConnectionParameters;
import cz.auderis.audatty.ssh.probe.SshProbeDefinition;
import cz.auderis.audatty.ssh.probe.SshProbeExecutor;
import cz.auderis.audatty.ssh.probe.SshProbeResult;
import cz.auderis.audatty.ssh.probe.StandardProbeCatalog;
import net.miginfocom.swing.MigLayout;

import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import java.awt.BorderLayout;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.IOException;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Explicit profile selection followed by separate canary and batch reviews. */
public final class CanaryProbeDialog {
    private static final String TITLE = "Canary Probes";

    public record Reviewed(CanaryProbeRun.Target target, BooleanSupplier current,
                    Function<BooleanSupplier, Optional<SshConnectionParameters>> login) {}

    private CanaryProbeDialog() {}

    public static void show(JFrame owner, ConnectionInventory inventory, Function<ConnectionInventory.Result, Optional<Reviewed>> review,
                     SshProbeExecutor executor) {
        var catalog = StandardProbeCatalog.definitions();
        var profiles = inventory.search("").stream().filter(result -> !result.ambiguous()).toList();
        var choices = new JComboBox<>(catalog.stream().map(SshProbeDefinition::name).toArray(String[]::new));
        var list = new JList<>(profiles.toArray(ConnectionInventory.Result[]::new));
        choices.getAccessibleContext().setAccessibleName("Probe");
        list.getAccessibleContext().setAccessibleName("Saved profiles");
        list.setVisibleRowCount(9);
        var renderer = plainRenderer();
        list.setCellRenderer((view, value, index, selected, focused) -> renderer.getListCellRendererComponent(
                view, value.name() + " · " + value.destination() + " [" + value.key().externalForm() + "]",
                index, selected, focused));
        var form = new JPanel(new MigLayout("insets 0, fill", "[grow]", "[][][grow]"));
        form.add(new JLabel("Select one read-only probe and two to four saved profiles with pinned SSH host keys."), "wrap");
        form.add(choices, "growx, wrap");
        form.add(new JScrollPane(list), "grow, push");
        if (ask(owner, form, "Review selected profiles") != 0) {
            return;
        }
        var selected = list.getSelectedValuesList();
        if (selected.size() < 2 || selected.size() > CanaryProbeRun.MAX_TARGETS) {
            notice(owner, "Select two to four saved profiles.");
            return;
        }
        var candidates = selected.stream().map(review).flatMap(Optional::stream).toList();
        if (candidates.size() != selected.size()) {
            notice(owner, "A selected profile changed, lacks an SSH account, or has no readable pinned host key.");
            return;
        }

        var canaries = new JComboBox<>(candidates.stream().map(candidate -> candidate.target().label())
                .toArray(String[]::new));
        canaries.setRenderer(plainRenderer());
        canaries.setSelectedIndex(-1);
        canaries.getAccessibleContext().setAccessibleName("First profile to run");
        var chooseCanary = new JPanel(new MigLayout("insets 0", "[grow]"));
        chooseCanary.add(new JLabel("Choose the first profile to run."), "wrap");
        chooseCanary.add(canaries, "growx");
        if (ask(owner, chooseCanary, "Review run") != 0 || canaries.getSelectedIndex() < 0) {
            return;
        }
        try {
            var run = new CanaryProbeRun(catalog.get(choices.getSelectedIndex()),
                    candidates.stream().map(Reviewed::target).toList(), candidates.get(canaries.getSelectedIndex()).target());
            new Progress(owner, run, candidates, executor).show();
        } catch (IllegalArgumentException invalid) {
            notice(owner, invalid.getMessage());
        }
    }

    private static int ask(JFrame owner, JPanel panel, String action) {
        Object[] actions = {action, "Cancel"};
        return ResizableOptionPane.showOptionDialog(owner, panel, TITLE, JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE,
                null, actions, actions[1]);
    }

    private static DefaultListCellRenderer plainRenderer() {
        var renderer = new DefaultListCellRenderer();
        renderer.putClientProperty("html.disable", true);
        return renderer;
    }

    private static void notice(JFrame owner, String message) {
        ResizableOptionPane.showMessageDialog(owner, message, TITLE, JOptionPane.INFORMATION_MESSAGE);
    }

    private static boolean currentOnEdt(BooleanSupplier predicate) {
        if (SwingUtilities.isEventDispatchThread()) {
            return predicate.getAsBoolean();
        }
        var check = new FutureTask<>(predicate::getAsBoolean);
        SwingUtilities.invokeLater(check);
        try {
            return check.get();
        } catch (InterruptedException cancelled) {
            Thread.currentThread().interrupt();
            return false;
        } catch (ExecutionException unavailable) {
            return false;
        }
    }

    private static final class Progress {
        private final JDialog dialog;
        private final CanaryProbeRun run;
        private final List<Reviewed> targets;
        private final SshProbeExecutor executor;
        private final JButton canary = new JButton("Run canary");
        private final JButton batch = new JButton("Run remaining profiles");
        private final JButton stop = new JButton("Stop");
        private final JLabel status = new JLabel();
        private final JTextArea evidence = new JTextArea(20, 65);
        private SwingWorker<SshProbeResult, Void> worker;
        private boolean resolving;

        Progress(JFrame owner, CanaryProbeRun run, List<Reviewed> targets, SshProbeExecutor executor) {
            this.dialog = new JDialog(owner, TITLE, false);
            this.run = run;
            this.targets = List.copyOf(targets);
            this.executor = executor;
        }

        void show() {
            var controls = new JPanel(new MigLayout("insets 8, fillx", "[grow][][][]"));
            controls.add(status, "growx");
            controls.add(canary);
            controls.add(batch);
            controls.add(stop);
            evidence.setEditable(false);
            dialog.add(controls, BorderLayout.NORTH);
            dialog.add(new JScrollPane(evidence), BorderLayout.CENTER);
            canary.addActionListener(event -> {
                if (run.approveCanary()) {
                    next();
                }
            });
            batch.addActionListener(event -> {
                if (run.releaseBatch()) {
                    next();
                }
            });
            stop.addActionListener(event -> {
                if (run.phase() == CanaryProbeRun.Phase.COMPLETE || run.phase() == CanaryProbeRun.Phase.STOPPED) {
                    dialog.dispose();
                } else {
                    cancel();
                }
            });
            dialog.addWindowListener(new WindowAdapter() {
                @Override public void windowClosed(WindowEvent event) { cancel(); }
            });
            dialog.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
            refresh();
            HelpSurfaces.attach(dialog, "probes.canary");
            dialog.pack();
            dialog.setLocationRelativeTo(dialog.getOwner());
            dialog.setVisible(true);
        }

        private boolean current() {
            return dialog.isShowing() && targets.stream().allMatch(target -> target.current().getAsBoolean());
        }

        private void next() {
            run.next().ifPresent(target -> {
                if (!current()) {
                    run.stop("A reviewed profile, host key, or connection authority changed.", false);
                    refresh();
                    return;
                }
                status.setText("Preparing SSH login…");
                resolving = true;
                updateButtons();
                var reviewed = targets.stream().filter(candidate -> candidate.target().equals(target)).findFirst().orElseThrow();
                BooleanSupplier permitted = () -> currentOnEdt(this::allowed);
                Optional<SshConnectionParameters> parameters;
                try {
                    parameters = reviewed.login().apply(permitted);
                } catch (RuntimeException failure) {
                    parameters = Optional.empty();
                } finally {
                    resolving = false;
                }
                var destination = target.destination();
                if (!allowed() || parameters.filter(value -> destination.host().equals(value.host())
                        && destination.port() == value.port() && destination.account().equals(value.username())
                        && value.reviewedRoute() == null).isEmpty()) {
                    run.stop("SSH login was cancelled or the reviewed connection is unavailable.", false);
                    refresh();
                    return;
                }
                start(parameters.orElseThrow(), target, permitted);
            });
        }

        private boolean allowed() {
            return (run.phase() == CanaryProbeRun.Phase.CANARY || run.phase() == CanaryProbeRun.Phase.BATCH) && current();
        }

        private void start(SshConnectionParameters parameters, CanaryProbeRun.Target target, BooleanSupplier permitted) {
            status.setText("Running " + run.probe().name() + "…");
            worker = new SwingWorker<>() {
                @Override protected SshProbeResult doInBackground() throws IOException {
                    return executor.executePinned(parameters, run.probe(), target.fingerprint(),
                            () -> !isCancelled() && permitted.getAsBoolean());
                }

                @Override protected void done() {
                    worker = null;
                    if (isCancelled() || !allowed()) {
                        run.stop("The probe was cancelled or the reviewed connection changed.", true);
                    } else {
                        record();
                    }
                    refresh();
                    if (run.phase() == CanaryProbeRun.Phase.BATCH) {
                        next();
                    }
                }

                private void record() {
                    try {
                        run.record(get());
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        run.stop("The probe was interrupted.", true);
                    } catch (ExecutionException unavailable) {
                        run.stop("The SSH connection or probe could not be verified.", true);
                    }
                }
            };
            worker.execute();
        }

        private void cancel() {
            run.stop("Stopped by operator.", worker != null);
            if (worker != null) {
                worker.cancel(true);
            }
            refresh();
        }

        private void refresh() {
            updateButtons();
            status.setText(switch (run.phase()) {
                case REVIEW_CANARY -> "Review the action and target order.";
                case REVIEW_BATCH -> "Review the verified canary before running the remaining profiles.";
                case COMPLETE -> "All selected profiles verified.";
                case STOPPED -> run.stopReason();
                default -> "Running " + run.probe().name() + "…";
            });
            var rows = run.order().stream().map(target -> run.outcomes().stream()
                    .filter(outcome -> outcome.target().equals(target)).findFirst()
                    .map(Progress::format).orElseGet(() -> target.caption() + "\nNOT RUN")).toList();
            evidence.setText(run.probe().name() + " · SSH no-PTY\n" + run.probe().command() + "\n\n"
                    + java.util.stream.IntStream.range(0, rows.size())
                    .mapToObj(index -> (index == 0 ? "Canary\n" : "Batch " + index + "\n") + rows.get(index))
                    .collect(Collectors.joining("\n\n")));
            evidence.setCaretPosition(0);
        }

        private static String format(CanaryProbeRun.Outcome outcome) {
            var result = outcome.evidence();
            var line = outcome.target().caption() + "\n" + outcome.state() + " · " + outcome.detail();
            return result == null ? line : line + "\n" + "Exit " + result.exitCode().stream().mapToObj(Integer::toString)
                    .findFirst().orElse("unknown") + " · " + result.duration().toMillis() + " ms\nFacts " + result.parsedFields();
        }

        private void updateButtons() {
            canary.setEnabled(run.phase() == CanaryProbeRun.Phase.REVIEW_CANARY);
            batch.setEnabled(run.phase() == CanaryProbeRun.Phase.REVIEW_BATCH);
            stop.setEnabled(!resolving);
            stop.setText(run.phase() == CanaryProbeRun.Phase.COMPLETE || run.phase() == CanaryProbeRun.Phase.STOPPED
                    ? "Close" : "Stop");
        }
    }
}
