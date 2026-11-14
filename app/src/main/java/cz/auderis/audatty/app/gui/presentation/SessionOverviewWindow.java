package cz.auderis.audatty.app.gui.presentation;

import cz.auderis.audatty.app.gui.shell.SessionAppearance;
import cz.auderis.audatty.app.gui.shell.WindowPlacementSupport;
import cz.auderis.audatty.settings.WindowPlacement;
import cz.auderis.audatty.terminal.swing.TerminalMirrorPanel;
import cz.auderis.audatty.terminal.swing.TerminalPanel;
import cz.auderis.audatty.terminal.swing.TerminalPanelPreferences;

import javax.swing.AbstractAction;
import javax.swing.DefaultListCellRenderer;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.KeyStroke;
import javax.swing.ListSelectionModel;
import javax.swing.Timer;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Frame;
import java.awt.event.ActionEvent;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.function.Supplier;

/** Live read-only miniature grid and keyboard switcher. */
public final class SessionOverviewWindow extends JDialog {
    private static final long serialVersionUID = 1L;

    public record Entry(String id, String label, SessionAppearance appearance, String state,
                        TerminalPanel source, boolean committed) {
        @Override public String toString() {
            return label + " · " + appearance.accessibleEnvironment() + " · " + state
                    + (committed ? " · Displayed" : "");
        }
    }

    private final transient Supplier<List<Entry>> source;
    private final transient Predicate<String> activate;
    private final transient Runnable cancel;
    private final transient Map<String, Preview> previews = new HashMap<>();
    private final DefaultListModel<Entry> sessions = new DefaultListModel<>();
    private final JList<Entry> list = new JList<>(sessions);
    private final JScrollPane scroll = new JScrollPane(list);
    private final JCheckBox listView = new JCheckBox("List view");
    private final JButton open = new JButton("Activate Session");
    private final JLabel status = new JLabel(" ");
    private final transient Timer refresh = new Timer(200, event -> updateSessions());
    private final transient WindowPlacementSupport placement;

    public SessionOverviewWindow(JFrame owner, Supplier<List<Entry>> entries, Predicate<String> activate, Runnable cancel) {
        super(owner, "Session Overview", false);
        this.source = entries;
        this.activate = activate;
        this.cancel = cancel;
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        setMinimumSize(new Dimension(400, 270));
        setSize(800, 480);
        setLocationRelativeTo(owner);
        placement = new WindowPlacementSupport(this);

        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.getAccessibleContext().setAccessibleName("Open sessions");
        var simpleRenderer = new DefaultListCellRenderer();
        simpleRenderer.putClientProperty("html.disable", true);
        list.setCellRenderer((view, value, index, selected, focused) -> {
            var label = (JLabel) simpleRenderer.getListCellRendererComponent(view, value, index, selected, focused);
            if (value == null || listView.isSelected()) return label;
            return previews.computeIfAbsent(value.id(), unused -> new Preview(value)).update(value, label);
        });
        list.addListSelectionListener(event -> open.setEnabled(list.getSelectedValue() != null));
        list.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent event) {
                int index = list.locationToIndex(event.getPoint());
                if (event.getClickCount() == 2 && index >= 0 && list.getCellBounds(index, index).contains(event.getPoint())) {
                    activateCandidate();
                }
            }
        });
        bind(list, JComponent.WHEN_FOCUSED, KeyEvent.VK_ENTER, "activate", this::activateCandidate);
        bind(getRootPane(), JComponent.WHEN_IN_FOCUSED_WINDOW, KeyEvent.VK_ESCAPE, "cancel", this::cancel);
        open.addActionListener(event -> activateCandidate());
        open.setEnabled(false);
        var close = new JButton("Cancel");
        close.addActionListener(event -> cancel());
        listView.addActionListener(event -> changeListMode());
        var actions = new JPanel(new FlowLayout(FlowLayout.TRAILING));
        actions.add(listView);
        actions.add(status);
        actions.add(close);
        actions.add(open);
        add(scroll, BorderLayout.CENTER);
        add(actions, BorderLayout.SOUTH);
        changeListMode();
        refresh.setCoalesce(true);
        addComponentListener(new ComponentAdapter() {
            @Override public void componentShown(ComponentEvent event) { refresh.start(); }
            @Override public void componentHidden(ComponentEvent event) {
                refresh.stop();
                sessions.clear();
                previews.clear();
            }
        });
        addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent event) { cancel(); }
            @Override public void windowClosed(WindowEvent event) {
                refresh.stop();
                previews.clear();
                sessions.clear();
            }
        });
    }

    public void open() {
        if (!isShowing()) {
            updateModel();
            chooseInitialCandidate();
            setVisible(true);
        }
        toFront();
        list.requestFocusInWindow();
    }

    public void setPlacement(WindowPlacement saved) {
        placement.restore(saved, new Dimension(800, 480));
    }

    public Optional<WindowPlacement> placement() {
        return placement.snapshot();
    }

    private void changeListMode() {
        list.setLayoutOrientation(listView.isSelected() ? JList.VERTICAL : JList.HORIZONTAL_WRAP);
        list.setVisibleRowCount(0);
        list.setFixedCellWidth(listView.isSelected() ? -1 : 248);
        list.setFixedCellHeight(listView.isSelected() ? -1 : 158);
        list.repaint();
    }

    private void updateSessions() {
        if (!isShowing() || (getOwner() instanceof Frame frame && (frame.getExtendedState() & Frame.ICONIFIED) != 0)) return;
        updateModel();
        if (!listView.isSelected()) {
            var visible = scroll.getViewport().getViewRect();
            list.repaint(visible);
        }
    }

    private void updateModel() {
        List<Entry> latest = source.get();
        if (latest.equals(java.util.Collections.list(sessions.elements()))) return;
        var current = list.getSelectedValue();
        String selectedId = current == null ? null : current.id();
        list.clearSelection();
        sessions.clear();
        sessions.addAll(latest);
        previews.keySet().retainAll(latest.stream().map(Entry::id).collect(java.util.stream.Collectors.toSet()));
        if (selectedId != null) {
            for (int i = 0; i < latest.size(); i++) {
                if (selectedId.equals(latest.get(i).id())) {
                    list.setSelectedIndex(i);
                    break;
                }
            }
        }
        status.setText(latest.isEmpty() ? "No open sessions" : latest.size() + " open");
    }

    private void chooseInitialCandidate() {
        for (int index = 0; index < sessions.size(); index++) {
            if (sessions.get(index).committed()) {
                list.setSelectedIndex(index);
                list.ensureIndexIsVisible(index);
                return;
            }
        }
    }

    private void activateCandidate() {
        var candidate = list.getSelectedValue();
        if (candidate == null) return;
        if (activate.test(candidate.id())) {
            setVisible(false);
        } else {
            updateModel();
        }
    }

    private void cancel() {
        placement.snapshot();
        setVisible(false);
        cancel.run();
    }

    private static void bind(JComponent component, int scope, int key, String id, Runnable run) {
        component.getInputMap(scope).put(KeyStroke.getKeyStroke(key, 0), id);
        component.getActionMap().put(id, new AbstractAction() {
            @Override public void actionPerformed(ActionEvent event) { run.run(); }
        });
    }

    private static final class Preview {
        private final JPanel cell = new JPanel(new BorderLayout());
        private final JLabel title = new JLabel();
        private final TerminalMirrorPanel mirror;
        private TerminalPanelPreferences preferences;
        private SessionAppearance appearance;

        private Preview(Entry entry) {
            preferences = entry.source().preferences();
            mirror = new TerminalMirrorPanel(entry.source().screen(), preferences);
            mirror.setCursorVisible(false);
            title.putClientProperty("html.disable", true);
            cell.add(title, BorderLayout.NORTH);
            cell.add(mirror, BorderLayout.CENTER);
        }

        private Component update(Entry entry, JLabel palette) {
            if (!entry.source().preferences().equals(preferences)) {
                preferences = entry.source().preferences();
                mirror.applyPreferences(preferences);
            }
            if (!entry.appearance().equals(appearance)) {
                appearance = entry.appearance();
                cell.setBorder(appearance.perimeter());
            }
            title.setText(entry.toString());
            title.setForeground(palette.getForeground());
            title.setBackground(palette.getBackground());
            title.setOpaque(true);
            cell.getAccessibleContext().setAccessibleName(entry.toString());
            return cell;
        }
    }
}
