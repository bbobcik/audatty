package cz.auderis.audatty.app;

import cz.auderis.audatty.ssh.SshConnectionParameters;
import cz.auderis.audatty.ssh.probe.SshProbeDefinition;
import cz.auderis.audatty.ssh.probe.SshProbeExecutor;
import cz.auderis.audatty.ssh.probe.SshProbeResult;
import cz.auderis.audatty.ssh.probe.StandardProbeCatalog;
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
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/** One reviewed target and fixed no-PTY probes, with in-memory previous observations. */
final class HumanProbeDialog {
    private HumanProbeDialog() {}

    record Target(String profileKey, String host, int port, String account) {
        String caption() {
            return account + "@" + host + ":" + port;
        }
    }

    record Observation(Target target, String probeId, Instant observedAt, SshProbeResult result) {}

    static final class History {
        private static final int MAX_RESULTS = 64;
        private static final int MAX_CHARACTERS = 64 * 1024;
        private static final Duration RETENTION = Duration.ofMinutes(15);
        private record Key(Target target, String probe) {}
        private final LinkedHashMap<Key, Observation> observations = new LinkedHashMap<>();
        private final Clock clock = Clock.systemUTC();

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

        java.util.List<Observation> forTarget(Target target) {
            Instant now = clock.instant();
            return observations.values().stream().filter(value -> value.target().equals(target)
                    && now.isBefore(value.observedAt().plus(RETENTION))).toList();
        }
    }

    static void show(JFrame owner, Target target, SshProbeExecutor executor, History history,
                     Supplier<Optional<SshConnectionParameters>> parameters, BooleanSupplier current) {
        var dialog = new JDialog(owner, "Connection Probes", false);
        var catalog = StandardProbeCatalog.definitions();
        var choices = new JComboBox<>(catalog.stream().map(SshProbeDefinition::name).toArray(String[]::new));
        var run = new JButton("Run selected probe");
        var cancel = new JButton("Cancel probe");
        cancel.setEnabled(false);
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
        controls.add(status, "span 3");
        dialog.add(controls, BorderLayout.NORTH);
        dialog.add(new JScrollPane(evidence), BorderLayout.CENTER);

        class Action {
            SwingWorker<SshProbeResult, Void> worker;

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
                run.setEnabled(false);
                cancel.setEnabled(true);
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
                            var observation = new Observation(target, probe.id(), Instant.now(), result);
                            var previous = history.remember(observation);
                            evidence.setText(render(observation, previous));
                            evidence.setCaretPosition(0);
                            status.setText("Completed: " + result.status());
                        } catch (InterruptedException exception) {
                            Thread.currentThread().interrupt();
                            status.setText("Probe interrupted.");
                        } catch (ExecutionException exception) {
                            status.setText("Probe could not finish. Review connection diagnostics.");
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
        }
        var action = new Action();
        run.addActionListener(event -> action.run());
        cancel.addActionListener(event -> action.cancel());
        dialog.addWindowListener(new WindowAdapter() {
            @Override public void windowClosed(WindowEvent event) { action.cancel(); }
        });
        dialog.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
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
                + "\n" + (result.parsedFields().isEmpty() || observation.result().parsedFields().isEmpty()
                ? "Comparison unknown" : result.parsedFields().equals(observation.result().parsedFields())
                ? "No change in observed facts" : "Observed facts changed")).orElse(text);
    }
}
