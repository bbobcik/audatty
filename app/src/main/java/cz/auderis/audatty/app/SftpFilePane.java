package cz.auderis.audatty.app;

import net.miginfocom.swing.MigLayout;

import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import java.util.List;
import java.util.Optional;

/** The displayed entries and their directory request state for one SFTP pane. */
final class SftpFilePane<P, E> {
    private final SftpPaneState<P, E> state = new SftpPaneState<>();
    private final DefaultListModel<E> model = new DefaultListModel<>();
    private final JList<E> files = new JList<>(model);

    JList<E> files() {
        return files;
    }

    long invalidate() {
        long generation = state.invalidate();
        model.clear();
        return generation;
    }

    boolean isCurrent(long generation) {
        return state.isCurrent(generation);
    }

    boolean complete(long generation, P path, List<E> entries) {
        if (!state.complete(generation, path, entries)) return false;
        entries.forEach(model::addElement);
        return true;
    }

    Optional<SftpPaneState.Listing<P, E>> current() {
        return state.current();
    }

    List<E> selection() {
        return files.getSelectedValuesList();
    }

    JPanel panel(String title, JTextField path, JButton refresh, JComponent shortcut, JLabel status,
                 JComponent... actions) {
        var pane = new JPanel(new MigLayout("insets 8, fill", "[grow,fill][]", "[][][grow,fill][][][]"));
        var label = new JLabel(title);
        label.setLabelFor(path);
        pane.add(label, "span, wrap");
        pane.add(path, "wmin 0");
        pane.add(refresh, "wrap");
        pane.add(new JScrollPane(files), "span, wmin 0, hmin 80, wrap");
        var actionRow = new JPanel(new MigLayout("insets 0", "", "[]"));
        for (JComponent action : actions) {
            actionRow.add(action);
        }
        pane.add(actionRow, "span, wrap");
        pane.add(shortcut, "span, wrap");
        pane.add(status, "span, wmin 0, wrap");
        return pane;
    }
}
