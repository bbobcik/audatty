package cz.auderis.audatty.app.gui.dialog;

import cz.auderis.audatty.app.gui.HelpSurfaces;
import cz.auderis.audatty.terminal.core.TerminalScreen;
import cz.auderis.audatty.terminal.core.TerminalTextMatch;
import cz.auderis.audatty.terminal.swing.TerminalPanel;
import cz.auderis.corusco.core.command.ActionDescriptor;
import cz.auderis.corusco.core.command.CommandFactory;
import cz.auderis.corusco.core.key.ActionKey;
import cz.auderis.corusco.core.key.ResourceKey;
import cz.auderis.corusco.swing.binding.BindingScope;
import cz.auderis.corusco.swing.command.SwingActionAdapter;
import net.miginfocom.swing.MigLayout;

import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.Timer;
import java.awt.event.KeyEvent;
import java.util.List;

/** Local text search for one session's live main screen and retained history. */
public final class TerminalFindDialog extends JDialog {

    private static final long serialVersionUID = 1L;
    private static final int ROWS_PER_TICK = 128;
    private static final long NANOS_PER_TICK = 4_000_000L;

    private final transient BindingScope bindings = new BindingScope();
    private final transient TerminalPanel terminal;
    private final JTextField queryField = new JTextField(24);
    private final JLabel status = new JLabel(" ");
    private final transient Timer scanTimer = new Timer(10, event -> scan());
    private transient TerminalTextMatch lastMatch;
    private transient String query = "";
    private transient long oldest;
    private transient long newest;
    private transient long row;
    private transient long remaining;
    private transient int direction;
    private transient int startingColumn;

    public TerminalFindDialog(JFrame owner, String sessionTitle, TerminalPanel terminal) {
        super(owner, "Find in " + sessionTitle, false);
        this.terminal = terminal;
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        JLabel label = new JLabel("Find");
        label.setLabelFor(queryField);
        SwingActionAdapter next = command("next", "Next", () -> startSearch(1));
        SwingActionAdapter previous = command("previous", "Previous", () -> startSearch(-1));
        SwingActionAdapter close = command("close", "Close", this::dispose);

        JPanel content = new JPanel(new MigLayout("insets 12, fillx", "[][grow,fill][][][]"));
        content.add(label);
        content.add(queryField);
        content.add(new JButton(previous));
        JButton nextButton = new JButton(next);
        content.add(nextButton);
        content.add(new JButton(close), "wrap");
        content.add(status, "span, growx");
        setContentPane(content);
        HelpSurfaces.mark(getRootPane(), "terminal.find");
        getRootPane().setDefaultButton(nextButton);
        getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
                     .put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), close.command().key());
        getRootPane().getActionMap().put(close.command().key(), close);
        pack();
        setLocationRelativeTo(owner);
    }

    private SwingActionAdapter command(String id, String label, Runnable handler) {
        String key = "terminal/find/" + id;
        var descriptor = ActionDescriptor.action(ActionKey.of(key), ResourceKey.of(key, String.class));
        return bindings.add(new SwingActionAdapter(CommandFactory.command(descriptor, ignored -> handler.run()), ignored -> label));
    }

    private void startSearch(int step) {
        scanTimer.stop();
        String newQuery = queryField.getText();
        if (!newQuery.equals(query)) {
            lastMatch = null;
        }
        query = newQuery;
        if (query.isEmpty()) {
            status.setText("Enter text to find.");
            return;
        }
        if (terminal.alternateScreen()) {
            status.setText("Search is available on the main screen.");
            return;
        }
        TerminalScreen screen = terminal.screen();
        long liveTop = screen.scrolledLineCount();
        oldest = liveTop - screen.scrollbackSize();
        newest = liveTop + screen.size().rows() - 1;
        direction = step;
        if (lastMatch != null && (lastMatch.line() < oldest || lastMatch.line() > newest)) {
            lastMatch = null;
        }
        row = lastMatch == null ? (step > 0 ? oldest : newest) : lastMatch.line();
        remaining = newest - oldest + 1 + (lastMatch == null ? 0 : 1);
        startingColumn = lastMatch == null ? (step > 0 ? -1 : Integer.MAX_VALUE) : lastMatch.firstColumn();
        status.setText("Searching…");
        scan();
        if (remaining > 0) {
            scanTimer.start();
        }
    }

    private void scan() {
        if (terminal.alternateScreen()) {
            finish("Search is available on the main screen.");
            return;
        }
        long start = System.nanoTime();
        for (int count = 0; count < ROWS_PER_TICK && remaining > 0; count++) {
            List<TerminalTextMatch> matches = terminal.screen().findTextInLine(row, query);
            for (TerminalTextMatch match : direction > 0 ? matches : matches.reversed()) {
                boolean pastStart = direction > 0
                        ? match.firstColumn() > startingColumn
                        : match.firstColumn() < startingColumn;
                if (pastStart && terminal.revealTextMatch(match)) {
                    lastMatch = match;
                    finish(" ");
                    return;
                }
            }
            remaining--;
            startingColumn = direction > 0 ? -1 : Integer.MAX_VALUE;
            row += direction;
            if (row > newest || row < oldest) {
                row = direction > 0 ? oldest : newest;
            }
            if (System.nanoTime() - start >= NANOS_PER_TICK) {
                break;
            }
        }
        if (remaining == 0) {
            finish("No match.");
        }
    }

    private void finish(String message) {
        remaining = 0;
        scanTimer.stop();
        status.setText(message);
    }

    @Override
    public void dispose() {
        scanTimer.stop();
        bindings.close();
        super.dispose();
    }
}
