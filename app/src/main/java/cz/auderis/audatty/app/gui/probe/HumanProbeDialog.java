package cz.auderis.audatty.app.gui.probe;

import cz.auderis.audatty.app.gui.HelpSurfaces;
import cz.auderis.audatty.app.diagnostics.OperationDiagnostics;

import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import cz.auderis.audatty.app.probe.ProbeObservationProjector;
import cz.auderis.audatty.ssh.SshConnectionParameters;
import cz.auderis.audatty.ssh.probe.SshProbeDefinition;
import cz.auderis.audatty.ssh.probe.SshProbeExecutor;
import cz.auderis.audatty.ssh.probe.SshProbeResult;
import cz.auderis.audatty.ssh.probe.StandardProbeCatalog;
import lombok.extern.slf4j.Slf4j;
import net.miginfocom.swing.MigLayout;

import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.SwingWorker;
import java.awt.BorderLayout;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/** One reviewed target and fixed no-PTY probes, with in-memory previous observations. */
@Slf4j
public final class HumanProbeDialog {
    private HumanProbeDialog() {}

    public record Target(String profileKey, String host, int port, String account) {
        String caption() {
            return account + "@" + host + ":" + port;
        }
    }

    public record Observation(Target target, String probeId, Instant observedAt, SshProbeResult result) {}

    public static final class History {
        private static final int MAX_RESULTS = 64;
        private static final int MAX_CHARACTERS = 64 * 1024;
        private static final Duration RETENTION = Duration.ofMinutes(15);
        private record Key(Target target, String probe) {}
        private final LinkedHashMap<Key, Observation> observations = new LinkedHashMap<>();
        private final Clock clock;

        public History() {
            this(Clock.systemUTC());
        }

        History(Clock clock) {
            this.clock = clock;
        }

        Optional<Observation> remember(Observation value) {
            Instant now = clock.instant();
            observations.values().removeIf(result -> !now.isBefore(result.observedAt().plus(RETENTION)));
            Key key = new Key(value.target(), value.probeId());
            Observation previous = observations.remove(key);
            observations.put(key, value);
            while (observations.size() > MAX_RESULTS || characters() > MAX_CHARACTERS) {
                observations.pollFirstEntry();
            }
            return Optional.ofNullable(previous);
        }

        private long characters() {
            return observations.values().stream().mapToLong(value -> (long) value.target().profileKey().length()
                    + value.target().caption().length() + value.probeId().length()
                    + value.result().parsedFields().entrySet().stream()
                    .mapToLong(field -> (long) field.getKey().length() + field.getValue().length()).sum()).sum();
        }

        public List<Observation> forTarget(Target target) {
            Instant now = clock.instant();
            return observations.values().stream().filter(value -> value.target().equals(target)
                    && now.isBefore(value.observedAt().plus(RETENTION))).toList();
        }

        List<Observation> otherTargets(Observation current) {
            Instant now = clock.instant();
            if (!now.isBefore(current.observedAt().plus(RETENTION))
                    || !current.equals(observations.get(new Key(current.target(), current.probeId())))) {
                return List.of();
            }
            return observations.values().stream().filter(candidate -> !candidate.target().equals(current.target())
                    && candidate.probeId().equals(current.probeId())
                    && now.isBefore(candidate.observedAt().plus(RETENTION))).toList().reversed();
        }
    }

    public static void show(JFrame owner, Target target, SshProbeExecutor executor, History history,
                     Supplier<Optional<SshConnectionParameters>> parameters, BooleanSupplier current) {
        var dialog = new JDialog(owner, "Connection Probes", false);
        var catalog = StandardProbeCatalog.definitions();
        var choices = new JComboBox<>(catalog.stream().map(SshProbeDefinition::name).toArray(String[]::new));
        choices.getAccessibleContext().setAccessibleName("Probe");
        var run = new JButton("Run selected probe");
        var cancel = new JButton("Cancel probe");
        cancel.setEnabled(false);
        var compare = new JButton("Compare with Another Target…");
        compare.setEnabled(false);
        var status = new JLabel("Choose a read-only probe.");
        var evidence = new JTextArea(13, 56);
        evidence.setEditable(false);
        var controls = new JPanel(new MigLayout("insets 8, fillx", "[grow][][]"));
        var destination = new JLabel(target.caption());
        destination.putClientProperty("html.disable", true);
        controls.add(destination, "span 3, wrap");
        controls.add(choices, "growx");
        controls.add(run);
        controls.add(cancel, "wrap");
        controls.add(status, "span 2");
        controls.add(compare);
        dialog.add(controls, BorderLayout.NORTH);
        dialog.add(new JScrollPane(evidence), BorderLayout.CENTER);

        class Action {
            SwingWorker<SshProbeResult, Void> worker;
            Observation observation;

            void run() {
                if (worker != null || !current.getAsBoolean()) {
                    status.setText("The selected target changed.");
                    return;
                }
                var probe = catalog.get(choices.getSelectedIndex());
                var resolved = parameters.get().filter(value -> target.host().equals(value.host())
                        && target.port() == value.port() && target.account().equals(value.username()));
                if (resolved.isEmpty() || !current.getAsBoolean()) {
                    status.setText("Probe cancelled or target changed.");
                    return;
                }
                status.setText("Running " + probe.name() + "…");
                observation = null;
                evidence.setText("");
                run.setEnabled(false);
                cancel.setEnabled(true);
                compare.setEnabled(false);
                worker = new SwingWorker<>() {
                    @Override protected SshProbeResult doInBackground() throws java.io.IOException {
                        return executor.execute(resolved.orElseThrow(), probe, () -> !isCancelled());
                    }

                    @Override protected void done() {
                        worker = null;
                        run.setEnabled(true);
                        cancel.setEnabled(false);
                        if (isCancelled() || !dialog.isShowing() || !current.getAsBoolean()) {
                            status.setText("No current observation.");
                            return;
                        }
                        try {
                            SshProbeResult result = get();
                            observation = new Observation(target, probe.id(), history.clock.instant(), result);
                            var previous = history.remember(observation);
                            evidence.setText(render(observation, previous));
                            evidence.setCaretPosition(0);
                            status.setText(ProbeObservationProjector.observed(result) && result.status() == cz.auderis.audatty.ssh.probe.SshProbeStatus.FAILED
                                    ? "Observed: " + result.parsedFields() : switch (result.status()) {
                                case SUCCEEDED -> "Completed: " + result.status();
                                case TIMED_OUT -> OperationDiagnostics.report(log, "Run SSH probe", "TIMED_OUT",
                                        "The probe timed out. Check the network and server availability, then run it again.");
                                case FAILED -> OperationDiagnostics.report(log, "Run SSH probe", "REMOTE_FAILURE",
                                        "The remote check failed. Review its outcome below and confirm the service is available to this account.");
                                default -> OperationDiagnostics.report(log, "Run SSH probe", result.status().name(),
                                        "The probe returned no reliable result. Check that this probe is supported on the destination before retrying.");
                            });
                            compare.setEnabled(!history.otherTargets(observation).isEmpty());
                        } catch (InterruptedException exception) {
                            Thread.currentThread().interrupt();
                            status.setText(OperationDiagnostics.report(log, "Run SSH probe", "INTERRUPTED",
                                    "The probe was interrupted. Select Run selected probe to retry."));
                        } catch (ExecutionException exception) {
                            status.setText(OperationDiagnostics.forFailure(log, "Run SSH probe", exception,
                                    "The probe could not finish. Verify that the saved profile can connect, then run the probe again."));
                        }
                    }
                };
                worker.execute();
            }

            void cancel() {
                if (worker != null) {
                    worker.cancel(true);
                }
            }

            void compare() {
                var baseline = observation;
                if (baseline == null || !current.getAsBoolean()) {
                    return;
                }
                var options = history.otherTargets(baseline);
                if (options.isEmpty()) {
                    status.setText("No current observations from other targets for this probe.");
                    compare.setEnabled(false);
                    return;
                }
                var candidates = options.stream().map(HumanProbeDialog::comparisonLabel).toArray(String[]::new);
                var selection = new JComboBox<>(candidates);
                selection.setSelectedIndex(-1);
                selection.getAccessibleContext().setAccessibleName("Observation to compare");
                var review = new JPanel(new MigLayout("insets 0", "[grow]"));
                var baseLabel = new JLabel("Current observation: " + comparisonLabel(baseline));
                baseLabel.putClientProperty("html.disable", true);
                review.add(baseLabel, "wrap");
                review.add(selection, "growx");
                Object[] actions = { "Compare", "Cancel" };
                int choice = ResizableOptionPane.showOptionDialog(dialog, review, "Review Probe Comparison",
                        javax.swing.JOptionPane.DEFAULT_OPTION, javax.swing.JOptionPane.PLAIN_MESSAGE, null, actions, actions[1]);
                if (choice == 0 && selection.getSelectedIndex() >= 0 && current.getAsBoolean() && baseline == observation) {
                    var other = options.get(selection.getSelectedIndex());
                    if (history.otherTargets(baseline).contains(other)) {
                        evidence.setText(renderComparison(baseline, other));
                        evidence.setCaretPosition(0);
                    } else {
                        status.setText("The selected observation expired or was replaced.");
                    }
                }
            }
        }
        var action = new Action();
        run.addActionListener(event -> action.run());
        cancel.addActionListener(event -> action.cancel());
        compare.addActionListener(event -> action.compare());
        dialog.addWindowListener(new WindowAdapter() {
            @Override public void windowClosed(WindowEvent event) { action.cancel(); }
        });
        dialog.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
        HelpSurfaces.attach(dialog, "probes.connection");
        dialog.pack();
        dialog.setLocationRelativeTo(owner);
        dialog.setVisible(true);
    }

    static String render(Observation current, Optional<Observation> previous) {
        SshProbeResult result = current.result();
        String text = current.target().caption() + "\n" + current.probeId() + " • SSH no-PTY • " + current.observedAt()
                + "\nOutcome " + result.status() + "\nFacts " + result.parsedFields();
        return previous.map(observation -> text + "\n\nPrevious " + observation.observedAt() + " • "
                + observation.result().status() + "\nFacts " + observation.result().parsedFields()
                + "\n" + difference(current, observation)).orElse(text);
    }

    static String renderComparison(Observation baseline, Observation other) {
        return render(baseline, Optional.empty()) + "\n\nCompared with " + render(other, Optional.empty())
                + "\n\n" + difference(baseline, other);
    }

    private static String comparisonLabel(Observation value) {
        return value.target().caption() + " [" + value.target().profileKey() + "] • " + value.observedAt();
    }

    private static String difference(Observation left, Observation right) {
        var fields = left.result().parsedFields();
        var otherFields = right.result().parsedFields();
        if (!"COMPARED".equals(ProbeObservationProjector.comparisonReason(left.probeId(), right.probeId(),
                ProbeObservationProjector.observed(left.result()) && ProbeObservationProjector.observed(right.result()),
                fields.keySet(), otherFields.keySet()))) {
            return "Comparison unknown";
        }
        return fields.equals(otherFields) ? "Observed facts match" : "Observed facts differ";
    }
}
