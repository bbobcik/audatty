package cz.auderis.audatty.app.gui.help;

import cz.auderis.audatty.app.diagnostics.OperationDiagnostics;
import cz.auderis.audatty.app.help.HelpLibrary;
import cz.auderis.audatty.app.help.HelpReferences;
import lombok.extern.slf4j.Slf4j;
import net.miginfocom.swing.MigLayout;

import javax.swing.AbstractAction;
import javax.swing.Action;
import javax.swing.DefaultListCellRenderer;
import javax.swing.DefaultListModel;
import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTextField;
import javax.swing.JToolBar;
import javax.swing.JTree;
import javax.swing.KeyStroke;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.WindowConstants;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.text.DefaultEditorKit;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeCellRenderer;
import javax.swing.tree.TreePath;
import javax.swing.tree.TreeSelectionModel;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Component;
import java.awt.Desktop;
import java.awt.Dialog;
import java.awt.Dimension;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.event.ActionEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.io.IOException;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Contents and search beside one help topic. It stays usable while a modal dialog is open. */
@Slf4j
final class HelpWindow extends JFrame {
    private static final long serialVersionUID = 1L;
    private static final String CONTENTS = "contents";
    private static final float[] TEXT_SCALES = {0.85f, 1, 1.15f, 1.3f, 1.5f, 1.75f, 2};
    private static final int NORMAL_TEXT = 1;

    private static final class Visit {
        final String id;
        Point position = new Point();

        Visit(String id) { this.id = id; }
    }

    private final transient HelpLibrary library;
    private final transient HelpReferences references;
    private final HelpPane page;
    private final JScrollPane pageScroll;
    private final JTree tree;
    private final JTextField search = new JTextField();
    private final DefaultListModel<HelpLibrary.Topic> results = new DefaultListModel<>();
    private final JList<HelpLibrary.Topic> resultList = new JList<>(results);
    private final CardLayout navigationCards = new CardLayout();
    private final JPanel navigation = new JPanel(navigationCards);
    private final JPanel findBar = new JPanel(new MigLayout("insets 4 8 4 8", "[][220!][][][grow,fill][]"));
    private final JTextField findText = new JTextField();
    private final JLabel findStatus = new JLabel(" ");
    private final JLabel status = new JLabel();
    private final transient List<Visit> history = new ArrayList<>();
    /** Contents, then every topic as the contents tree lists them. */
    private final transient List<String> reading = new ArrayList<>();
    private int current = -1;
    private int textScale = NORMAL_TEXT;
    private boolean selecting;
    private final transient Action back = command("Back", KeyEvent.VK_LEFT, InputEvent.ALT_DOWN_MASK, () -> travel(-1));
    private final transient Action forward = command("Forward", KeyEvent.VK_RIGHT, InputEvent.ALT_DOWN_MASK, () -> travel(1));
    private final transient Action previousTopic = command("Previous Topic", KeyEvent.VK_LEFT, InputEvent.CTRL_DOWN_MASK, () -> step(-1));
    private final transient Action nextTopic = command("Next Topic", KeyEvent.VK_RIGHT, InputEvent.CTRL_DOWN_MASK, () -> step(1));
    private final transient Action smaller = command("Smaller Text", KeyEvent.VK_MINUS, InputEvent.CTRL_DOWN_MASK, () -> resizeText(textScale - 1));
    private final transient Action larger = command("Larger Text", KeyEvent.VK_EQUALS, InputEvent.CTRL_DOWN_MASK, () -> resizeText(textScale + 1));

    HelpWindow(HelpLibrary library, HelpReferences references) {
        super("Audatty Help");
        this.library = library;
        this.references = references;
        page = new HelpPane(library, this::follow);
        pageScroll = new JScrollPane(page, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED, JScrollPane.HORIZONTAL_SCROLLBAR_AS_NEEDED);
        pageScroll.setBorder(null);
        tree = tree();
        reading.add(CONTENTS);
        library.sections().forEach(section -> section.topics().forEach(topic -> reading.add(topic.id())));
        setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        setModalExclusionType(Dialog.ModalExclusionType.APPLICATION_EXCLUDE);
        setMinimumSize(new Dimension(720, 400));

        var topic = new JPanel(new BorderLayout());
        topic.add(toolBar(), BorderLayout.NORTH);
        topic.add(pageScroll, BorderLayout.CENTER);
        var bottom = new JPanel(new BorderLayout());
        bottom.add(findBar(), BorderLayout.NORTH);
        bottom.add(topicBar(), BorderLayout.SOUTH);
        topic.add(bottom, BorderLayout.SOUTH);
        // A smaller window takes the space from the contents first, because the widest table needs this much.
        topic.setMinimumSize(new Dimension(510, 0));
        var split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, navigation(), topic);
        split.setBorder(null);
        split.setDividerLocation(320);
        setContentPane(split);
        installKeys();
        page.setComponentPopupMenu(copyMenu());
        setSize(1060, 720);
    }

    /** Opens a topic, or the contents when {@code id} is null. */
    void open(String id) {
        String target = id == null ? CONTENTS : id;
        if (current >= 0 && history.get(current).id.equals(target)) return;
        leave();
        while (history.size() > current + 1) history.removeLast();
        history.add(new Visit(target));
        current = history.size() - 1;
        display();
    }

    private void travel(int direction) {
        int target = current + direction;
        if (target < 0 || target >= history.size()) return;
        leave();
        current = target;
        display();
    }

    private void step(int direction) {
        int target = reading.indexOf(history.get(current).id) + direction;
        if (target >= 0 && target < reading.size()) open(target == 0 ? null : reading.get(target));
    }

    private void leave() {
        if (current >= 0) history.get(current).position = pageScroll.getViewport().getViewPosition();
    }

    private void display() {
        var visit = history.get(current);
        page.setFontScale(TEXT_SCALES[textScale]);
        try {
            if (visit.id.equals(CONTENTS)) {
                page.show("Contents", contents());
            } else {
                String html = references.resolve(library.html(visit.id), command ->
                        log.warn("Help topic {} refers to an unavailable command reason=UNKNOWN_HELP_REFERENCE command={}", visit.id, command));
                page.show(library.title(visit.id).orElseThrow(), html);
            }
            status.setText(" ");
        } catch (IOException failure) {
            problem(visit.id);
        }
        setTitle(library.title(visit.id).map(title -> title + " – Audatty Help").orElse("Audatty Help"));
        back.setEnabled(current > 0);
        forward.setEnabled(current < history.size() - 1);
        int place = reading.indexOf(visit.id);
        previousTopic.setEnabled(place > 0);
        nextTopic.setEnabled(place >= 0 && place < reading.size() - 1);
        selectInTree(visit.id);
        // The new page has no size until it is laid out.
        SwingUtilities.invokeLater(() -> pageScroll.getViewport().setViewPosition(visit.position));
    }

    private void problem(String id) {
        String guidance = OperationDiagnostics.report(log, "Open help topic " + id, "HELP_TOPIC_UNAVAILABLE",
                "This help topic could not be opened. Choose another topic from the contents.");
        try {
            page.show("Help topic unavailable", "<html><body><h1>Help topic unavailable</h1><p>" + HelpReferences.escape(guidance)
                    + "</p><p><a href=\"help:" + CONTENTS + "\">Contents</a></p></body></html>");
        } catch (IOException impossible) {
            page.setText("");
        }
        status.setText(guidance);
    }

    private String contents() {
        var html = new StringBuilder("<html><body><h1>Audatty Help</h1>\n<p>Choose a topic, or type in the search field.</p>\n");
        for (var section : library.sections()) {
            html.append("<h2>").append(HelpReferences.escape(section.title())).append("</h2>\n<ul>\n");
            for (var topic : section.topics()) {
                html.append("<li><a href=\"help:").append(topic.id()).append("\">").append(HelpReferences.escape(topic.title())).append("</a></li>\n");
            }
            html.append("</ul>\n");
        }
        return html.append("</body></html>").toString();
    }

    private void follow(String target) {
        if (target.startsWith("help:")) {
            String id = target.substring("help:".length());
            open(id.equals(CONTENTS) ? null : id);
        } else if (target.startsWith("image:")) {
            showImage(target.substring("image:".length()));
        } else if (target.startsWith("https://")) {
            browse(URI.create(target));
        }
    }

    private void browse(URI address) {
        try {
            Desktop.getDesktop().browse(address);
        } catch (IOException | UnsupportedOperationException | SecurityException failure) {
            status.setText(OperationDiagnostics.report(log, "Open help link", "BROWSER_LAUNCH_FAILED",
                    "The browser did not open. Open " + address + " manually."));
        }
    }

    private void showImage(String source) {
        try {
            var picture = new JLabel(new ImageIcon(HelpPane.image(library, source)));
            var dialog = new JDialog(this, "Image – Audatty Help", false);
            dialog.setModalExclusionType(Dialog.ModalExclusionType.APPLICATION_EXCLUDE);
            dialog.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
            dialog.add(new JScrollPane(picture));
            dialog.getRootPane().registerKeyboardAction(_ -> dialog.dispose(), KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
                    JComponent.WHEN_IN_FOCUSED_WINDOW);
            dialog.pack();
            var screen = getGraphicsConfiguration().getBounds();
            dialog.setSize(Math.min(dialog.getWidth(), screen.width * 9 / 10), Math.min(dialog.getHeight(), screen.height * 9 / 10));
            dialog.setLocationRelativeTo(this);
            dialog.setVisible(true);
        } catch (IOException failure) {
            status.setText(OperationDiagnostics.report(log, "Open help image", "HELP_IMAGE_UNAVAILABLE",
                    "The full-size image could not be opened. The topic text covers the same information."));
        }
    }

    private void resizeText(int scale) {
        textScale = Math.clamp(scale, 0, TEXT_SCALES.length - 1);
        smaller.setEnabled(textScale > 0);
        larger.setEnabled(textScale < TEXT_SCALES.length - 1);
        leave();
        display();
    }

    private JToolBar toolBar() {
        var bar = new JToolBar();
        bar.setFloatable(false);
        for (var action : List.of(back, forward, command("Contents", KeyEvent.VK_HOME, InputEvent.ALT_DOWN_MASK, () -> open(null)))) bar.add(button(action));
        bar.addSeparator();
        bar.add(button(smaller));
        bar.add(button(larger));
        bar.addSeparator();
        bar.add(button(command("Find in Topic", KeyEvent.VK_F, InputEvent.CTRL_DOWN_MASK, this::showFindBar)));
        return bar;
    }

    private JPanel topicBar() {
        var bar = new JPanel(new MigLayout("insets 4 8 4 8", "[]push[]"));
        bar.add(button(previousTopic));
        bar.add(button(nextTopic));
        return bar;
    }

    private static JButton button(Action action) {
        var button = new JButton(action);
        button.setToolTipText(action.getValue(Action.SHORT_DESCRIPTION).toString());
        return button;
    }

    private Action command(String name, int key, int modifiers, Runnable operation) {
        var stroke = KeyStroke.getKeyStroke(key, modifiers);
        var action = action(name, operation);
        action.putValue(Action.ACCELERATOR_KEY, stroke);
        String keyName = key == KeyEvent.VK_EQUALS ? "Plus" : KeyEvent.getKeyText(key);
        action.putValue(Action.SHORT_DESCRIPTION, name + " (" + InputEvent.getModifiersExText(modifiers) + "+" + keyName + ")");
        bind(stroke, action);
        return action;
    }

    private static Action action(String name, Runnable operation) {
        return new AbstractAction(name) {
            private static final long serialVersionUID = 1L;
            @Override public void actionPerformed(ActionEvent event) { operation.run(); }
        };
    }

    private void bind(KeyStroke stroke, Action action) {
        getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(stroke, stroke.toString());
        getRootPane().getActionMap().put(stroke.toString(), action);
    }

    private void installKeys() {
        // The page and the lists use Ctrl+arrows to move or scroll, so they need the binding themselves.
        // Text fields keep it for moving by words.
        for (var component : List.of(page, tree, resultList)) {
            for (var action : List.of(previousTopic, nextTopic)) {
                var stroke = (KeyStroke) action.getValue(Action.ACCELERATOR_KEY);
                component.getInputMap().put(stroke, stroke.toString());
                component.getActionMap().put(stroke.toString(), action);
            }
        }
        bind(KeyStroke.getKeyStroke(KeyEvent.VK_K, InputEvent.CTRL_DOWN_MASK), action("Search", () -> {
            search.requestFocusInWindow();
            search.selectAll();
        }));
        for (int plus : new int[]{KeyEvent.VK_PLUS, KeyEvent.VK_ADD}) bind(KeyStroke.getKeyStroke(plus, InputEvent.CTRL_DOWN_MASK), larger);
        bind(KeyStroke.getKeyStroke(KeyEvent.VK_SUBTRACT, InputEvent.CTRL_DOWN_MASK), smaller);
        for (int zero : new int[]{KeyEvent.VK_0, KeyEvent.VK_NUMPAD0}) {
            bind(KeyStroke.getKeyStroke(zero, InputEvent.CTRL_DOWN_MASK), action("Normal Text", () -> resizeText(NORMAL_TEXT)));
        }
        bind(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), action("Close", () -> {
            if (findBar.isVisible()) hideFindBar();
            else dispose();
        }));
    }

    private JPanel navigation() {
        search.putClientProperty("JTextField.placeholderText", "Search help (Ctrl+K)");
        search.getAccessibleContext().setAccessibleName("Search help");
        search.getDocument().addDocumentListener(changed(this::updateResults));
        search.addActionListener(_ -> {
            if (!results.isEmpty()) open(results.firstElement().id());
        });
        search.registerKeyboardAction(_ -> {
            Component list = search.getText().isBlank() ? tree : resultList;
            list.requestFocusInWindow();
        }, KeyStroke.getKeyStroke(KeyEvent.VK_DOWN, 0), JComponent.WHEN_FOCUSED);
        resultList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        resultList.getAccessibleContext().setAccessibleName("Search results");
        resultList.setCellRenderer(new DefaultListCellRenderer() {
            private static final long serialVersionUID = 1L;
            @Override public Component getListCellRendererComponent(JList<?> list, Object value, int index, boolean selected, boolean focused) {
                return super.getListCellRendererComponent(list, ((HelpLibrary.Topic) value).title(), index, selected, focused);
            }
        });
        resultList.addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting() && resultList.getSelectedValue() != null) open(resultList.getSelectedValue().id());
        });
        var none = new JLabel("No topic contains all these words.", JLabel.CENTER);
        navigation.add(scroll(tree), "tree");
        navigation.add(scroll(resultList), "results");
        navigation.add(none, "none");
        var panel = new JPanel(new MigLayout("insets 8, fill, wrap 1", "[0,grow,fill]", "[][grow,fill][]"));
        panel.add(search);
        panel.add(navigation);
        status.putClientProperty("html.disable", true);
        panel.add(status);
        panel.setMinimumSize(new Dimension(180, 0));
        return panel;
    }

    private static JScrollPane scroll(JComponent component) {
        var scroll = new JScrollPane(component);
        scroll.setBorder(null);
        return scroll;
    }

    private void updateResults() {
        results.clear();
        String query = search.getText();
        results.addAll(library.search(query));
        navigationCards.show(navigation, query.isBlank() ? "tree" : results.isEmpty() ? "none" : "results");
    }

    private JTree tree() {
        var root = new DefaultMutableTreeNode();
        for (var section : library.sections()) {
            var node = new DefaultMutableTreeNode(section);
            section.topics().forEach(topic -> node.add(new DefaultMutableTreeNode(topic)));
            root.add(node);
        }
        var topics = new JTree(root) {
            private static final long serialVersionUID = 1L;
            @Override public String convertValueToText(Object value, boolean selected, boolean expanded, boolean leaf, int row, boolean focused) {
                return switch (((DefaultMutableTreeNode) value).getUserObject()) {
                    case HelpLibrary.Section section -> section.title();
                    case HelpLibrary.Topic topic -> topic.title();
                    case null, default -> "Contents";
                };
            }
        };
        topics.setRootVisible(false);
        topics.setShowsRootHandles(true);
        topics.getSelectionModel().setSelectionMode(TreeSelectionModel.SINGLE_TREE_SELECTION);
        topics.getAccessibleContext().setAccessibleName("Help contents");
        var renderer = new DefaultTreeCellRenderer();
        renderer.setLeafIcon(null);
        renderer.setOpenIcon(null);
        renderer.setClosedIcon(null);
        topics.setCellRenderer(renderer);
        for (int row = 0; row < topics.getRowCount(); row++) topics.expandRow(row);
        topics.addTreeSelectionListener(event -> {
            if (!selecting && event.isAddedPath() && ((DefaultMutableTreeNode) event.getPath().getLastPathComponent()).getUserObject()
                    instanceof HelpLibrary.Topic topic) open(topic.id());
        });
        return topics;
    }

    private void selectInTree(String id) {
        selecting = true;
        try {
            tree.clearSelection();
            var nodes = ((DefaultMutableTreeNode) tree.getModel().getRoot()).depthFirstEnumeration();
            while (nodes.hasMoreElements()) {
                var node = (DefaultMutableTreeNode) nodes.nextElement();
                if (node.getUserObject() instanceof HelpLibrary.Topic topic && topic.id().equals(id)) {
                    var path = new TreePath(node.getPath());
                    tree.setSelectionPath(path);
                    var row = tree.getPathBounds(path);
                    // Moves only up or down, so that the section titles stay in view.
                    if (row != null) tree.scrollRectToVisible(new Rectangle(tree.getVisibleRect().x, row.y, 1, row.height));
                }
            }
        } finally {
            selecting = false;
        }
    }

    private JPanel findBar() {
        var label = new JLabel("Find");
        label.setLabelFor(findText);
        findText.getDocument().addDocumentListener(changed(() -> find(true)));
        findText.addActionListener(_ -> find(true));
        findText.registerKeyboardAction(_ -> find(false), KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, InputEvent.SHIFT_DOWN_MASK),
                JComponent.WHEN_FOCUSED);
        findBar.add(label);
        findBar.add(findText);
        findBar.add(new JButton(action("Previous", () -> find(false))));
        findBar.add(new JButton(action("Next", () -> find(true))));
        findBar.add(findStatus);
        findBar.add(new JButton(action("Close", this::hideFindBar)));
        findBar.setVisible(false);
        return findBar;
    }

    private void showFindBar() {
        findBar.setVisible(true);
        findBar.revalidate();
        findText.requestFocusInWindow();
        findText.selectAll();
    }

    private void hideFindBar() {
        findBar.setVisible(false);
        page.clearMatches();
        page.requestFocusInWindow();
    }

    private void find(boolean next) {
        int matches = page.find(findText.getText(), next);
        findStatus.setText(findText.getText().isBlank() ? " " : matches == 0 ? "Not found" : matches == 1 ? "1 match" : matches + " matches");
    }

    private JPopupMenu copyMenu() {
        var menu = new JPopupMenu();
        var copy = new JMenuItem("Copy");
        copy.addActionListener(_ -> page.copy());
        var all = new JMenuItem("Select All");
        all.addActionListener(_ -> page.getActionMap().get(DefaultEditorKit.selectAllAction)
                .actionPerformed(new ActionEvent(page, ActionEvent.ACTION_PERFORMED, null)));
        menu.add(copy);
        menu.add(all);
        return menu;
    }

    void focusPage() { page.requestFocusInWindow(); }

    private static DocumentListener changed(Runnable operation) {
        return new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent event) { operation.run(); }
            @Override public void removeUpdate(DocumentEvent event) { operation.run(); }
            @Override public void changedUpdate(DocumentEvent event) { operation.run(); }
        };
    }
}
