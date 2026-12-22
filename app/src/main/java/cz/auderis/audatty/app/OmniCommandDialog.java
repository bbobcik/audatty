package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.HelpSurfaces;
import cz.auderis.audatty.app.gui.dialog.FixedWidthFonts;
import cz.auderis.audatty.app.gui.help.HelpDesktop;
import net.miginfocom.swing.MigLayout;

import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.Component;
import java.awt.KeyboardFocusManager;
import java.awt.event.InputEvent;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Supplier;

/** The field and its anchored autocomplete list share one keyboard focus. */
final class OmniCommandDialog extends JDialog {
    private static final long serialVersionUID = 1L;

    record Item(String name, String searchableDetails, String detail, BiConsumer<OmniCommandDialog, Boolean> accept) {}

    private final JTextField query = new JTextField(44);
    private final JList<Item> results = new JList<>();
    private final JLabel destination = new JLabel();
    private final JLabel status = new JLabel(" ");
    private final Component previousFocus = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
    private final transient Map<Character, Function<String, List<Item>>> handlers;
    private final transient Supplier<Optional<String>> snippetDestination;
    private boolean enterDown;
    private boolean terminalEnter;
    private boolean accepting;
    private transient Item pendingItem;
    private AtomicBoolean sendPermit;

    /** @param handlers find the items for the text that follows each prefix */
    OmniCommandDialog(JFrame owner, Map<Character, Function<String, List<Item>>> handlers,
                      Supplier<Optional<String>> snippetDestination) {
        super(owner, "Omni-command", ModalityType.APPLICATION_MODAL);
        this.handlers = Map.copyOf(handlers);
        this.snippetDestination = snippetDestination;
        query.getAccessibleContext().setAccessibleName("Omni-command");
        query.setFont(FixedWidthFonts.defaultFont(query.getFont().getSize2D()));
        results.getAccessibleContext().setAccessibleName("Omni-command suggestions");
        results.setFocusable(false);
        results.setVisibleRowCount(7);
        results.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        results.setCellRenderer(new DefaultListCellRenderer() {
            @Override public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                                    boolean selected, boolean focused) {
                super.getListCellRendererComponent(list, "", index, selected, focused);
                putClientProperty("html.disable", true);
                if (value instanceof Item item) {
                    setText(item.detail().isBlank() ? item.name() : item.name() + "   " + item.detail());
                }
                return this;
            }
        });
        status.putClientProperty("html.disable", true);
        destination.putClientProperty("html.disable", true);
        var panel = new JPanel(new MigLayout("insets 10, fill, wrap 1", "[grow,fill]", "[][grow][][]"));
        panel.add(query);
        panel.add(new JScrollPane(results), "grow");
        panel.add(destination, "wmin 0, hidemode 3");
        panel.add(status, "wmin 0");
        setContentPane(panel);
        HelpSurfaces.attach(this, "app.omni");
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        addWindowListener(new WindowAdapter() {
            @Override public void windowOpened(WindowEvent event) { query.requestFocusInWindow(); }
            @Override public void windowClosing(WindowEvent event) { cancel(); }
            @Override public void windowClosed(WindowEvent event) { clearSendPermit(); }
        });
        query.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent event) { refresh(); }
            @Override public void removeUpdate(DocumentEvent event) { refresh(); }
            @Override public void changedUpdate(DocumentEvent event) { refresh(); }
        });
        query.addKeyListener(new KeyAdapter() {
            @Override public void keyPressed(KeyEvent event) {
                if (event.getKeyCode() == KeyEvent.VK_ENTER) {
                    if (!enterDown && (event.getModifiersEx() & ~InputEvent.SHIFT_DOWN_MASK) == 0) {
                        terminalEnter = event.isShiftDown();
                        pendingItem = results.getSelectedValue();
                    }
                    enterDown = true;
                    event.consume();
                }
            }
            @Override public void keyReleased(KeyEvent event) {
                if (event.getKeyCode() != KeyEvent.VK_ENTER) return;
                event.consume();
                var item = pendingItem;
                enterDown = false;
                pendingItem = null;
                boolean appendEnter = terminalEnter;
                if (item != null) SwingUtilities.invokeLater(() -> {
                    if (isShowing() && item == results.getSelectedValue()) accept(item, appendEnter);
                });
            }
        });
        bind(query, KeyEvent.VK_UP, "previous", () -> move(-1));
        bind(query, KeyEvent.VK_DOWN, "next", () -> move(1));
        bind(query, KeyEvent.VK_ESCAPE, "cancel", this::cancel);
        refresh();
        pack();
        setLocationRelativeTo(owner);
    }

    private static void bind(JComponent component, int key, String id, Runnable command) {
        component.getInputMap().put(KeyStroke.getKeyStroke(key, 0), id);
        component.getActionMap().put(id, new AbstractAction() {
            @Override public void actionPerformed(java.awt.event.ActionEvent event) { command.run(); }
        });
    }

    private void refresh() {
        String text = query.getText().strip();
        List<Item> matches;
        String message = " ";
        destination.setVisible(false);
        if (text.isEmpty()) {
            matches = List.of(hint('.', "Switch session"), hint('+', "Send sensitive snippet"), hint('?', "Search help"));
        } else {
            char prefix = text.charAt(0);
            var handler = handlers.get(prefix);
            if (handler == null) {
                matches = List.of();
                message = prefix == '?' ? HelpDesktop.UNAVAILABLE
                        : "Start with . to switch sessions, + to send a sensitive snippet or ? to search help.";
            } else {
                matches = handler.apply(text.substring(1).strip());
                message = prefix == '+' ? snippetGuidance(matches.isEmpty()) : matches.isEmpty() ? "No matches." : " ";
            }
        }
        results.setListData(matches.toArray(Item[]::new));
        if (!matches.isEmpty()) results.setSelectedIndex(0);
        guidance(message);
    }

    private String snippetGuidance(boolean empty) {
        var target = snippetDestination.get();
        target.ifPresent(value -> {
            destination.setText("Target: " + value);
            destination.setToolTipText(destination.getText());
            destination.setVisible(true);
        });
        if (target.isEmpty()) return "Switch to a connected session, then reopen Omni-command.";
        if (empty) return "No matching sensitive snippets.";
        return "Enter sends text. Shift+Enter also sends a terminal Enter.";
    }

    private Item hint(char prefix, String label) {
        return new Item(prefix + " " + label, "", "", (_, _) -> query.setText(Character.toString(prefix)));
    }

    private void move(int direction) {
        int count = results.getModel().getSize();
        if (count == 0) return;
        int index = Math.clamp(results.getSelectedIndex() + direction, 0, count - 1);
        results.setSelectedIndex(index);
        results.ensureIndexIsVisible(index);
    }

    private void accept(Item item, boolean enter) {
        if (accepting || sendPermit != null) return;
        accepting = true;
        try {
            item.accept().accept(this, enter);
        } finally {
            accepting = false;
        }
    }

    void guidance(String message) {
        status.setText(message);
        status.setToolTipText(message);
    }

    BooleanSupplier beginSend() {
        sendPermit = new AtomicBoolean(true);
        query.setEditable(false);
        guidance("Sending sensitive snippet…");
        return sendPermit::get;
    }

    void sendFailed(String message) {
        clearSendPermit();
        query.setEditable(true);
        guidance(message);
    }

    private void clearSendPermit() {
        if (sendPermit != null) sendPermit.set(false);
        sendPermit = null;
    }

    void restoreFocus() {
        if (previousFocus != null) SwingUtilities.invokeLater(() -> {
            if (previousFocus.isShowing()) previousFocus.requestFocusInWindow();
        });
    }

    private void cancel() {
        clearSendPermit();
        dispose();
        restoreFocus();
    }

    static List<Item> match(List<Item> items, String filter) {
        String needle = filter.strip().toLowerCase(Locale.ROOT);
        return items.stream().filter(item -> rank(item, needle) < 4)
                .sorted(Comparator.comparingInt((Item item) -> rank(item, needle))
                        .thenComparing(item -> item.name().toLowerCase(Locale.ROOT)))
                .toList();
    }

    private static int rank(Item item, String needle) {
        String name = item.name().toLowerCase(Locale.ROOT);
        if (name.equals(needle)) return 0;
        if (name.startsWith(needle)) return 1;
        if (name.contains(needle)) return 2;
        return item.searchableDetails().toLowerCase(Locale.ROOT).contains(needle) ? 3 : 4;
    }
}
