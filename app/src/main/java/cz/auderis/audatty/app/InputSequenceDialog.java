package cz.auderis.audatty.app;

import cz.auderis.audatty.app.diagnostics.PlatformNotice;
import cz.auderis.audatty.app.gui.HelpSurfaces;
import cz.auderis.audatty.app.gui.dialog.SensitiveTextDialog;

import cz.auderis.audatty.app.gui.session.ActiveSessionNode;
import cz.auderis.audatty.app.gui.session.InputTargetControl;

import cz.auderis.audatty.app.gui.editor.ServerSnippets;
import cz.auderis.audatty.app.gui.editor.SnippetEditor;

import cz.auderis.audatty.app.session.TerminalSessionCoordinator;
import cz.auderis.audatty.app.diagnostics.OperationDiagnostics;
import cz.auderis.audatty.app.snippets.SnippetFailure;

import java.awt.Font;
import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import cz.auderis.audatty.settings.PlatformChoice;
import cz.auderis.audatty.settings.ScopedInputSequences;
import net.miginfocom.swing.MigLayout;

import javax.swing.*;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Shows the effective catalog for the explicitly bound terminal. */
final class InputSequenceDialog extends JDialog {
    private static final long serialVersionUID = 1L;
    private static final Logger log = LoggerFactory.getLogger(InputSequenceDialog.class);
    // A sequence is not written for a known shell.
    private static final Set<String> BUILT_INS = ServerSnippets.BUILT_INS.stream()
            .filter(name -> !name.equals("audatty_shell")).collect(Collectors.toUnmodifiableSet());

    record Choice(ScopedInputSequences.Effective effective, String origin) {
        ScopedInputSequences.Entry entry() { return effective.entry(); }
        boolean remainsIn(List<Choice> current) {
            return current.stream().anyMatch(choice -> effective.equals(choice.effective()));
        }
        @Override public String toString() {
            return entry().name() + " · " + origin + (entry().sensitive() ? " · Sensitive" : "");
        }
    }

    @FunctionalInterface
    interface ReplaceValue {
        void edit(ActiveSessionNode session, Choice choice, BooleanSupplier current);
    }

    /** Supplies the variables of the profile behind a session. */
    @FunctionalInterface
    interface VariableSource {
        ServerSnippets.Context capture(ActiveSessionNode session) throws SnippetFailure;
    }

    private final InputTargetControl target;
    private final transient Function<ActiveSessionNode, List<Choice>> resolve;
    private final transient SensitiveTextVault vault;
    private final transient ReplaceValue setValue;
    private final transient VariableSource variables;
    private final JList<Choice> rows = new JList<>(new DefaultListModel<>());
    private final SnippetEditor text = new SnippetEditor("Sequence text", 12, 48, true);
    private final JCheckBox sensitiveOnly = new JCheckBox("Sensitive only");
    private final JButton send = new JButton("Send");
    private final JButton sendAndEnter = new JButton("Send + Enter");
    private final JButton oneOff = new JButton("Send One-Off Sensitive Text…");
    private final JButton replace = new JButton("Set Value…");
    private final JLabel notice = new JLabel(" ");
    private final transient HashMap<ScopedInputSequences.Effective, String> drafts = new HashMap<>();
    private transient List<Choice> visible = List.of();
    private transient ActiveSessionNode draftSession;
    private boolean loading;
    private boolean reviewing;
    private boolean sendingSensitive;

    InputSequenceDialog(JFrame owner, InputTargetControl target, Function<ActiveSessionNode, List<Choice>> resolve,
                        SensitiveTextVault vault, ReplaceValue setValue, VariableSource variables) {
        super(owner, "Input Sequences", false);
        this.target = target;
        this.resolve = resolve;
        this.vault = vault;
        this.setValue = setValue;
        this.variables = variables;
        setDefaultCloseOperation(HIDE_ON_CLOSE);
        rows.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        rows.setCellRenderer(new DefaultListCellRenderer() {
            { putClientProperty("html.disable", true); }
        });
        rows.getAccessibleContext().setAccessibleName("Available input sequences");
        rows.addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting() && !loading) showSelection();
        });
        text.onChange(this::edited);
        sensitiveOnly.addActionListener(event -> refreshRows());
        send.addActionListener(event -> review(false, false));
        sendAndEnter.addActionListener(event -> review(false, true));
        oneOff.addActionListener(event -> review(true, false));
        replace.addActionListener(event -> {
            var selected = rows.getSelectedValue();
            if (selected != null && selected.entry().sensitive()) {
                target.boundSession().ifPresent(session -> {
                    var binding = target.captureReviewGuard(session.coordinator());
                    BooleanSupplier current = () -> binding.getAsBoolean() && contains(session, selected);
                    if (current.getAsBoolean()) setValue.edit(session, selected, current);
                });
                refreshRows();
            }
        });
        var controls = new JPanel(new MigLayout("insets 8, fillx", "[][][grow][][]"));
        controls.add(sensitiveOnly, "span, wrap");
        controls.add(oneOff);
        controls.add(replace);
        controls.add(notice, "growx");
        controls.add(send);
        controls.add(sendAndEnter);
        var split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, new JScrollPane(rows), text);
        split.setResizeWeight(0.36);
        split.setDividerLocation(245);
        add(target, BorderLayout.NORTH);
        add(split, BorderLayout.CENTER);
        add(controls, BorderLayout.SOUTH);
        target.onTargetChanged(this::refreshRows);
        getContentPane().setPreferredSize(new Dimension(790, 435));
        HelpSurfaces.attach(this, "session.inputSequences");
        pack();
        setLocationRelativeTo(owner);
        refreshRows();
    }

    private void refreshRows() {
        var session = target.boundSession().orElse(null);
        boolean retargeted = session != draftSession;
        if (retargeted) {
            draftSession = session;
            drafts.clear();
        }
        List<Choice> effective = session == null ? List.of() : resolve.apply(session);
        List<Choice> next = effective.stream().filter(choice -> !sensitiveOnly.isSelected() || choice.entry().sensitive()).toList();
        if (retargeted || !visible.equals(next)) {
            var selection = rows.getSelectedValue();
            drafts.keySet().retainAll(effective.stream().map(Choice::effective).toList());
            visible = next;
            loading = true;
            try {
                var model = (DefaultListModel<Choice>) rows.getModel();
                model.clear();
                model.addAll(visible);
                int index = selection == null ? -1 : visible.indexOf(selection);
                if (!visible.isEmpty()) rows.setSelectedIndex(Math.max(0, index));
            } finally {
                loading = false;
            }
            showSelection();
        } else {
            refreshActions();
        }
    }

    private void showSelection() {
        var selected = rows.getSelectedValue();
        boolean normal = selected != null && !selected.entry().sensitive();
        loading = true;
        try {
            text.setEditable(normal);
            text.load(normal ? drafts.getOrDefault(selected.effective(), selected.entry().text()) : "");
        } finally {
            loading = false;
        }
        refreshActions();
    }

    private void edited() {
        var selected = rows.getSelectedValue();
        if (!loading && selected != null && !selected.entry().sensitive()) {
            drafts.put(selected.effective(), text.text());
        }
        refreshActions();
    }

    private void refreshActions() {
        var selected = rows.getSelectedValue();
        boolean secret = selected != null && selected.entry().sensitive();
        boolean missing = secret && (!vault.exists() || vault.isUnlocked() && !vault.contains(selected.entry().vaultId()));
        boolean enabled = target.isCurrent() && !reviewing && !sendingSensitive;
        boolean canSend = enabled && selected != null && (secret ? !missing : !text.text().isEmpty());
        send.setEnabled(canSend);
        sendAndEnter.setEnabled(canSend);
        oneOff.setEnabled(enabled);
        replace.setEnabled(enabled && secret);
        notice.setText(missing ? "No saved value." : secret ? "Stored in the vault." : " ");
    }

    private boolean contains(ActiveSessionNode session, Choice choice) {
        return choice.remainsIn(resolve.apply(session));
    }

    private void review(boolean singleUse, boolean enter) {
        var selected = rows.getSelectedValue();
        var session = target.boundSession().orElse(null);
        if (reviewing || sendingSensitive || session == null || !singleUse && selected == null) return;
        String template = text.text();
        reviewing = true;
        refreshActions();
        try {
            target.review((coordinator, destination) -> {
                var binding = target.captureReviewGuard(coordinator);
                BooleanSupplier current = () -> binding.getAsBoolean() && (singleUse || contains(session, selected));
                if (!current.getAsBoolean()) return;
                if (singleUse) {
                    var typed = SensitiveTextDialog.promptSensitiveText(this, "Send One-Off Sensitive Text",
                            destination, "Sensitive text");
                    typed.ifPresent(value -> sendSensitive(session, value, false, current));
                } else if (selected.entry().sensitive()) {
                    var failure = SavedSensitiveSequenceSend.send(this, vault, selected, current,
                            value -> queueSensitive(session, value, enter, current));
                    if (failure != null && failure != SavedSensitiveSequenceSend.Failure.VAULT_NOT_UNLOCKED) {
                        ResizableOptionPane.showMessageDialog(this, failure.guidance(), "Send Input Sequence", JOptionPane.WARNING_MESSAGE);
                    }
                } else {
                    reviewNormal(session, coordinator, destination, template, enter, current);
                }
            });
        } finally {
            reviewing = false;
            refreshRows();
        }
    }

    private void sendSensitive(ActiveSessionNode session, char[] value, boolean enter, BooleanSupplier current) {
        try {
            if (value.length == 0) {
                ResizableOptionPane.showMessageDialog(this, "Enter a value to send.", "Send Input Sequence", JOptionPane.WARNING_MESSAGE);
                return;
            }
            if (!queueSensitive(session, value, enter, current)) {
                String message = OperationDiagnostics.report(org.slf4j.LoggerFactory.getLogger(InputSequenceDialog.class),
                        "Send sensitive input sequence", "INPUT_TARGET_CHANGED",
                        "Sensitive text was not sent. Check the session and selected sequence, then try again.");
                ResizableOptionPane.showMessageDialog(this, message, "Send Input Sequence", JOptionPane.WARNING_MESSAGE);
            }
        } finally {
            Arrays.fill(value, '\0');
        }
    }

    private boolean queueSensitive(ActiveSessionNode session, char[] value, boolean enter, BooleanSupplier current) {
        sendingSensitive = session.coordinator().sendSensitiveText(value, enter, current, () -> true,
                written -> SwingUtilities.invokeLater(() -> {
                    sendingSensitive = false;
                    if (written) {
                        setVisible(false);
                    } else {
                        var failure = SavedSensitiveSequenceSend.Failure.WRITE_NOT_COMPLETED.report();
                        if (isShowing()) ResizableOptionPane.showMessageDialog(
                                this, failure.guidance(), "Send Input Sequence", JOptionPane.WARNING_MESSAGE);
                    }
                    refreshActions();
                }));
        if (sendingSensitive) session.disposeCommunicationDialog();
        return sendingSensitive;
    }

    private void reviewNormal(ActiveSessionNode session, TerminalSessionCoordinator coordinator, String destination,
                              String body, boolean enter, BooleanSupplier current) {
        var values = new LinkedHashMap<String, String>();
        var platform = PlatformNotice.NONE;
        try {
            var template = SequenceTemplate.parse(body);
            var resolved = new HashMap<String, String>();
            if (template.hasExpressions()) {
                var context = variables.capture(session);
                resolved.putAll(context.resolveVariables().apply(Map.of()));
                resolved.putAll(context.builtIns());
                platform = context.platform();
                platform.report(log);
                template.checkVariables(resolved, BUILT_INS);
            }
            for (var parameter : template.parameters()) {
                String value = ResizableOptionPane.showInputDialog(this, parameter.label(), "Procedure Parameter", JOptionPane.QUESTION_MESSAGE);
                if (value == null || !current.getAsBoolean()) return;
                values.put(parameter.name(), value);
            }
            var expanded = template.expand(values, resolved, BUILT_INS);
            var preview = new SnippetEditor("Reviewed sequence", 10, 58, false);
            preview.setFixedWidthFont(text.textArea().getFont());
            var platformLine = platform.status() == PlatformChoice.Status.NONE ? "" : "\n" + platform.text();
            preview.load(destination + platformLine + "\n\n" + expanded);
            preview.setEditable(false);
            Object[] choices = {enter ? sendAndEnter.getText() : send.getText(), "Cancel"};
            if (ResizableOptionPane.showOptionDialog(this, HelpSurfaces.withHelp(preview, "session.inputSequences"), "Review Procedure",
                    JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE, null, choices, choices[1]) == 0) {
                coordinator.replayInputSequence(expanded, enter, current);
            }
        } catch (SnippetFailure failure) {
            var message = OperationDiagnostics.report(log, "Send input sequence", failure.reason(), failure.getMessage());
            if (platform.reason() != null) message += "\n" + platform.text();
            ResizableOptionPane.showMessageDialog(this, HelpSurfaces.problem(this, message, failure.reason()),
                    "Send Input Sequence", JOptionPane.WARNING_MESSAGE);
        } catch (IllegalArgumentException failure) {
            ResizableOptionPane.showMessageDialog(this, failure.getMessage(), "Procedure Parameter", JOptionPane.WARNING_MESSAGE);
        }
    }

    boolean canClose() { return !reviewing; }

    void showDialog() {
        target.refresh();
        setVisible(true);
        toFront();
    }

    void setFixedWidthFont(Font font) {
        text.setFixedWidthFont(font);
    }

    void refreshTarget() {
        if (isShowing()) target.refresh();
    }

    void selectFrom(Supplier<Optional<ActiveSessionNode>> selection, boolean retarget) {
        target.selectFrom(selection, retarget || target.boundSession().isEmpty());
    }
}
