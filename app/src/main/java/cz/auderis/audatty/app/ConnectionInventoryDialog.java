package cz.auderis.audatty.app;

import net.miginfocom.swing.MigLayout;

import javax.swing.AbstractAction;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.ListSelectionModel;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.Dimension;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.util.function.Predicate;
import java.util.function.Supplier;

/** Keyboard-accessible local search that reveals a profile for review in the connection manager. */
final class ConnectionInventoryDialog {
    private ConnectionInventoryDialog() { }

    static void show(JFrame owner, Supplier<ConnectionInventory> capture, Predicate<ConnectionInventory.Result> reveal) {
        var dialog = new JDialog(owner, "Find Saved Connections", false);
        var query = new JTextField(32);
        var queryLabel = new JLabel("Search");
        queryLabel.setLabelFor(query);
        queryLabel.setDisplayedMnemonic(KeyEvent.VK_S);
        var results = new JList<ConnectionInventory.Result>();
        results.getAccessibleContext().setAccessibleName("Matching saved connections");
        results.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        var renderer = new DefaultListCellRenderer();
        renderer.putClientProperty("html.disable", true);
        results.setCellRenderer((list, value, row, selected, focused) ->
                renderer.getListCellRendererComponent(list, resultLabel(value), row, selected, focused));
        var scroll = new JScrollPane(results);
        scroll.setPreferredSize(new Dimension(660, 280));

        var status = new JLabel(" ");
        var identity = new JLabel(" ");
        identity.putClientProperty("html.disable", true);
        var showProfile = new JButton("Show Profile");
        var close = new JButton("Close");
        class Search implements DocumentListener {
            private ConnectionInventory inventory = capture.get();

            void refresh() {
                inventory = capture.get();
                update();
            }

            private void update() {
                populate(results, status, inventory, query.getText());
            }

            @Override public void insertUpdate(DocumentEvent event) { update(); }
            @Override public void removeUpdate(DocumentEvent event) { update(); }
            @Override public void changedUpdate(DocumentEvent event) { update(); }
        }
        var search = new Search();
        Runnable choose = () -> {
            var result = results.getSelectedValue();
            if (result == null || result.ambiguous()) {
                return;
            }
            if (reveal.test(result)) {
                dialog.dispose();
            } else {
                search.refresh();
                status.setText("That profile changed or is unavailable. Choose a current result.");
            }
        };
        query.getDocument().addDocumentListener(search);
        showProfile.setEnabled(false);
        results.addListSelectionListener(event -> {
            var result = results.getSelectedValue();
            showProfile.setEnabled(result != null && !result.ambiguous());
            identity.setText(result == null ? " " : result.key().sourceId() + " / " + result.key().nodeId());
        });
        query.addActionListener(event -> choose.run());
        showProfile.addActionListener(event -> choose.run());
        close.addActionListener(event -> dialog.dispose());
        bind(query, JComponent.WHEN_FOCUSED, KeyEvent.VK_DOWN, "next-profile", () -> move(results, 1));
        bind(query, JComponent.WHEN_FOCUSED, KeyEvent.VK_UP, "previous-profile", () -> move(results, -1));
        bind(results, JComponent.WHEN_FOCUSED, KeyEvent.VK_ENTER, "show-profile", choose);
        bind(dialog.getRootPane(), JComponent.WHEN_IN_FOCUSED_WINDOW, KeyEvent.VK_ESCAPE, "close-inventory", dialog::dispose);

        var view = new JPanel(new MigLayout("insets 12, fill", "[][grow][right]", "[][grow][][]"));
        view.add(queryLabel);
        view.add(query, "span 2, growx, wrap");
        view.add(scroll, "span 3, grow, wrap");
        view.add(identity, "span 3, growx, wmin 0, wrap");
        view.add(status, "span 2, growx");
        view.add(showProfile, "split 2");
        view.add(close);
        dialog.setContentPane(view);
        dialog.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
        dialog.setMinimumSize(new Dimension(560, 270));
        search.update();
        dialog.pack();
        dialog.setLocationRelativeTo(owner);
        dialog.setVisible(true);
        query.requestFocusInWindow();
    }

    private static void populate(JList<ConnectionInventory.Result> results, JLabel status, ConnectionInventory inventory, String query) {
        var matches = inventory.search(query);
        results.setListData(matches.toArray(ConnectionInventory.Result[]::new));
        if (matches.isEmpty()) {
            status.setText(query.isBlank() ? "No saved connections." : "No matching saved connections.");
        } else {
            results.setSelectedIndex(0);
            results.ensureIndexIsVisible(0);
            status.setText(matches.size() == 1 ? "1 saved connection" : matches.size() + " saved connections");
        }
    }

    private static String resultLabel(ConnectionInventory.Result result) {
        return result.name() + "  |  " + result.provenance() + "  |  " + result.destination()
                + (result.groups().isEmpty() ? "" : "  |  " + result.groups())
                + (result.ambiguous() ? "  |  Duplicate profile ID: " + result.key().nodeId() : "");
    }

    private static void move(JList<?> results, int delta) {
        if (results.getModel().getSize() > 0) {
            int next = Math.clamp(results.getSelectedIndex() + delta, 0, results.getModel().getSize() - 1);
            results.setSelectedIndex(next);
            results.ensureIndexIsVisible(next);
        }
    }

    private static void bind(JComponent component, int scope, int key, String name, Runnable callback) {
        component.getInputMap(scope).put(KeyStroke.getKeyStroke(key, 0), name);
        component.getActionMap().put(name, new AbstractAction() {
            @Override public void actionPerformed(ActionEvent event) { callback.run(); }
        });
    }
}
