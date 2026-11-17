package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.connection.ConnectionTagChips;
import cz.auderis.audatty.app.gui.connection.InventoryViewDialog;

import cz.auderis.audatty.app.diagnostics.OperationDiagnostics;

import net.miginfocom.swing.MigLayout;

import javax.swing.AbstractAction;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JComboBox;
import javax.swing.DefaultComboBoxModel;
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
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.List;
import java.util.Optional;
import cz.auderis.audatty.settings.TagDefinition;
import cz.auderis.audatty.settings.InventoryQuery;
import cz.auderis.audatty.settings.SavedInventoryView;
import cz.auderis.audatty.settings.ViewOrganization;
import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;

/** Keyboard-accessible local search that reveals a profile for review in the connection manager. */
final class ConnectionInventoryDialog {
    private ConnectionInventoryDialog() { }

    record Actions(Supplier<ConnectionInventory> capture, Predicate<ConnectionInventory.Result> reveal,
                   Predicate<ConnectionInventory.Result> open, Supplier<List<TagDefinition>> tags,
                   BiFunction<List<ConnectionInventory.Result>, JDialog, Boolean> editTags,
                   Consumer<JDialog> manageTags, Supplier<ViewOrganization> views,
                   BiFunction<JDialog, InventoryQuery, InventoryQuery> editFilter,
                   BiFunction<JDialog, ViewOrganization, Boolean> saveViews,
                   Function<ConnectionInventory.Result, Optional<String>> openBlocker) {}

    static void show(JFrame owner, Actions actions) {
        var dialog = new JDialog(owner, "Find Saved Connections", false);
        var query = new JTextField(32);
        var queryLabel = new JLabel("Search");
        queryLabel.setLabelFor(query);
        queryLabel.setDisplayedMnemonic(KeyEvent.VK_S);
        var results = new JList<ConnectionInventory.Result>();
        results.getAccessibleContext().setAccessibleName("Matching saved connections");
        results.setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
        var renderer = new DefaultListCellRenderer();
        renderer.putClientProperty("html.disable", true);
        var renderTags = new java.util.HashMap<String, TagDefinition>();
        results.setCellRenderer((list, value, row, selected, focused) -> {
            var label = (JLabel) renderer.getListCellRendererComponent(list, resultLabel(value), row, selected, focused);
            label.setIcon(ConnectionTagChips.icon(renderTags.values().stream()
                    .filter(tag -> value.tags().contains(tag.id())).sorted(java.util.Comparator.comparing(TagDefinition::label))
                    .toList(), label.getFontMetrics(label.getFont())));
            label.setHorizontalTextPosition(JLabel.LEADING);
            return label;
        });
        var scroll = new JScrollPane(results);
        scroll.setPreferredSize(new Dimension(660, 280));

        var status = new JLabel(" ");
        var unavailable = new JLabel();
        unavailable.setVisible(false);
        var metadata = new JButton("Profile Details…");
        metadata.setEnabled(false);
        var showProfile = new JButton("Show Profile");
        var openProfile = new JButton("Open Session");
        var editTags = new javax.swing.JMenuItem("Edit Tags…");
        editTags.setEnabled(false);
        var manageTags = new javax.swing.JMenuItem("Manage Tags…");
        var options = new JButton("Filters & Views…");
        var filterTag = new JComboBox<TagChoice>();
        var filterLabel = new JLabel("Tag");
        filterLabel.setLabelFor(filterTag);
        var viewFilter = new JLabel(" ");
        viewFilter.putClientProperty("html.disable", true);
        var clearView = new JButton("Clear View");
        clearView.setVisible(false);
        var close = new JButton("Close");
        class Search implements DocumentListener {
            private ConnectionInventory inventory;
            private InventoryQuery criteria = InventoryQuery.empty();
            private String currentView;
            private boolean favorites;
            private javax.swing.SwingWorker<List<ConnectionInventory.Result>, Void> matching;
            private long searchRevision;

            void refresh() {
                inventory = actions.capture().get();
                String selected = filterTag.getSelectedItem() instanceof TagChoice choice ? choice.id() : "";
                var tags = actions.tags().get();
                renderTags.clear();
                tags.forEach(tag -> renderTags.put(tag.id(), tag));
                var choices = new DefaultComboBoxModel<TagChoice>();
                choices.addElement(new TagChoice("", "All tags"));
                tags.forEach(tag -> choices.addElement(new TagChoice(tag.id(), tag.label())));
                filterTag.setModel(choices);
                for (int i = 0; i < choices.getSize(); i++) {
                    if (choices.getElementAt(i).id().equals(selected)) {
                        filterTag.setSelectedIndex(i);
                        break;
                    }
                }
                update();
            }

            private void update() {
                if (matching != null) {
                    matching.cancel(true);
                    matching = null;
                }
                long revision = ++searchRevision;
                TagChoice choice = (TagChoice) filterTag.getSelectedItem();
                var filter = activeFilter(choice == null ? "" : choice.id());
                if (favorites && filter.profiles().isEmpty()) {
                    results.setListData(new ConnectionInventory.Result[0]);
                    status.setText("No favorites. Clear View and mark a profile as a favorite.");
                    return;
                }
                var snapshot = inventory;
                if (snapshot.size() < 1000) {
                    present(snapshot, filter, snapshot.search(filter));
                    return;
                }
                results.setEnabled(false);
                showProfile.setEnabled(false);
                openProfile.setEnabled(false);
                editTags.setEnabled(false);
                metadata.setEnabled(false);
                status.setText("Searching…");
                matching = new javax.swing.SwingWorker<>() {
                    @Override protected List<ConnectionInventory.Result> doInBackground() {
                        return snapshot.search(filter);
                    }

                    @Override protected void done() {
                        if (revision != searchRevision || !dialog.isDisplayable()) {
                            return;
                        }
                        try {
                            present(snapshot, filter, get());
                        } catch (InterruptedException failure) {
                            Thread.currentThread().interrupt();
                        } catch (java.util.concurrent.ExecutionException failure) {
                            status.setText(OperationDiagnostics.report(org.slf4j.LoggerFactory.getLogger(ConnectionInventoryDialog.class),
                                    "Search inventory", "INVENTORY_FILTER_FAILED",
                                    "Search could not finish. Clear the filters and try again."));
                        }
                    }
                };
                matching.execute();
            }

            private void present(ConnectionInventory snapshot, InventoryQuery filter, List<ConnectionInventory.Result> matches) {
                results.setEnabled(true);
                populate(results, status, snapshot, filter, matches);
                if (favorites) {
                    var missing = actions.views().get().missingFavorites(snapshot.availableProfiles());
                    if (!missing.isEmpty()) {
                        status.setText(status.getText() + " · " + missing.size() + " unavailable");
                    }
                }
            }

            private InventoryQuery activeFilter(String tag) {
                var includes = new java.util.HashSet<>(criteria.includedTags());
                if (!tag.isEmpty()) {
                    includes.add(tag);
                }
                return new InventoryQuery(includes, criteria.excludedTags(), criteria.sourceIds(), query.getText(),
                        favorites ? actions.views().get().favorites() : criteria.profiles(), criteria.includedPredicates(),
                        criteria.excludedPredicates(), criteria.facets(), criteria.groups());
            }

            private void apply(InventoryQuery filter, String id, String label, boolean favoritesOnly) {
                criteria = filter;
                currentView = id;
                favorites = favoritesOnly;
                viewFilter.setText(label);
                clearView.setVisible(!label.isBlank());
                filterTag.setSelectedIndex(0);
                query.setText(filter.text());
                update();
            }

            private void viewActions() {
                var views = actions.views().get();
                var choices = new javax.swing.JPopupMenu();
                choices.add(editTags);
                choices.add(manageTags);
                choices.addSeparator();
                menuItem(choices, "Edit Filters…", () -> {
                    TagChoice tag = (TagChoice) filterTag.getSelectedItem();
                    var edited = actions.editFilter().apply(dialog, activeFilter(tag == null ? "" : tag.id()));
                    if (edited != null) {
                        apply(edited, currentView, "Custom filters", false);
                    }
                });
                menuItem(choices, "Save Current Filters as View…", () -> saveView(views, null));
                if (currentView != null) {
                    var editing = views.views().stream().filter(view -> view.id().equals(currentView)).findFirst();
                    editing.ifPresent(view -> menuItem(choices, "Update Current Saved View…", () -> saveView(views, view)));
                }
                if (!views.views().isEmpty()) {
                    menuItem(choices, "Open Saved View…", () -> {
                        var view = InventoryViewDialog.choose(dialog, views.views(), "Open Saved View");
                        if (view != null && inventory.hasUnresolvedReferences(view.query())) {
                            status.setText(OperationDiagnostics.report(org.slf4j.LoggerFactory.getLogger(ConnectionInventoryDialog.class),
                                    "Open saved view", "FILTER_REFERENCES_MISSING",
                                    "The view references a missing tag or predicate. Repair the saved view or delete it."));
                        } else if (view != null) {
                            apply(view.query(), view.id(), "View · " + view.label(), false);
                        }
                    });
                    menuItem(choices, "Delete Saved View…", () -> {
                        var view = InventoryViewDialog.choose(dialog, views.views(), "Delete Saved View");
                        if (view != null && ResizableOptionPane.showConfirmDialog(dialog, "Delete the selected saved view?",
                                "Delete Saved View", javax.swing.JOptionPane.OK_CANCEL_OPTION) == javax.swing.JOptionPane.OK_OPTION
                                && actions.saveViews().apply(dialog, views.withoutView(view.id())) && view.id().equals(currentView)) {
                            apply(InventoryQuery.empty(), null, " ", false);
                        }
                    });
                }
                choices.addSeparator();
                menuItem(choices, "Show Favorites", () -> apply(InventoryQuery.empty(), null, "Favorites", true));
                var selection = results.getSelectedValuesList();
                if (selection.size() == 1 && !selection.getFirst().ambiguous()) {
                    var identity = selection.getFirst().identity();
                    boolean favorite = views.favorites().contains(identity);
                    menuItem(choices, favorite ? "Remove Selected Favorite" : "Favorite Selected Profile", () -> {
                        if (actions.saveViews().apply(dialog, views.withFavorite(identity, !favorite))) {
                            refresh();
                        }
                    });
                }
                if (favorites) {
                    var missing = views.missingFavorites(inventory.availableProfiles());
                    if (!missing.isEmpty()) {
                        menuItem(choices, "Review Unavailable Favorites…", () -> {
                            var list = new JList<>(missing.stream().map(key -> key.sourceId() + " / " + key.profileId()).toArray(String[]::new));
                            list.setVisibleRowCount(Math.min(8, missing.size()));
                            Object[] buttons = {"Keep Favorites", "Remove Unavailable"};
                            int answer = ResizableOptionPane.showOptionDialog(dialog, new JScrollPane(list), "Unavailable Favorites",
                                    javax.swing.JOptionPane.DEFAULT_OPTION, javax.swing.JOptionPane.PLAIN_MESSAGE, null, buttons, buttons[0]);
                            if (answer == 1) {
                                var updated = views;
                                for (var ref : missing) {
                                    updated = updated.withFavorite(ref, false);
                                }
                                if (actions.saveViews().apply(dialog, updated)) {
                                    refresh();
                                }
                            }
                        });
                    }
                }
                choices.show(options, 0, options.getHeight());
            }

            private void saveView(ViewOrganization views, SavedInventoryView existing) {
                var label = ResizableOptionPane.showInputDialog(dialog, "View name", "Save View", javax.swing.JOptionPane.PLAIN_MESSAGE);
                if (label == null) {
                    return;
                }
                var tag = (TagChoice) filterTag.getSelectedItem();
                try {
                    var saved = new SavedInventoryView(existing == null ? java.util.UUID.randomUUID().toString() : existing.id(),
                            label, activeFilter(tag == null ? "" : tag.id()));
                    if (actions.saveViews().apply(dialog, views.withView(saved))) {
                        apply(saved.query(), saved.id(), "View · " + saved.label(), false);
                    }
                } catch (IllegalArgumentException failure) {
                    var guidance = OperationDiagnostics.report(org.slf4j.LoggerFactory.getLogger(ConnectionInventoryDialog.class),
                            "Save view", "INVALID_VIEW_NAME", "Choose a distinct nonempty view name and try again.");
                    ResizableOptionPane.showMessageDialog(dialog, guidance, "Save View", javax.swing.JOptionPane.WARNING_MESSAGE);
                }
            }

            @Override public void insertUpdate(DocumentEvent event) { update(); }
            @Override public void removeUpdate(DocumentEvent event) { update(); }
            @Override public void changedUpdate(DocumentEvent event) { update(); }
        }
        var search = new Search();
        Runnable choose = () -> {
            if (!results.isEnabled()) {
                return;
            }
            var result = results.getSelectedValuesList().size() == 1 ? results.getSelectedValue() : null;
            if (result == null || result.ambiguous()) {
                return;
            }
            if (actions.reveal().test(result)) {
                dialog.dispose();
            } else {
                search.refresh();
                status.setText("That profile changed or is unavailable. Choose a current result.");
            }
        };
        query.getDocument().addDocumentListener(search);
        filterTag.addActionListener(event -> search.update());
        showProfile.setEnabled(false);
        Runnable updateOpen = () -> {
            var result = results.getSelectedValue();
            boolean single = result != null && results.getSelectedIndices().length == 1 && !result.ambiguous();
            var blocker = single ? actions.openBlocker().apply(result) : Optional.<String>empty();
            openProfile.setEnabled(single && blocker.isEmpty());
            openProfile.setToolTipText(blocker.orElse(null));
            unavailable.setText(blocker.orElse(""));
            unavailable.setVisible(blocker.isPresent());
        };
        results.addListSelectionListener(event -> {
            var result = results.getSelectedValue();
            var selected = results.getSelectedValuesList();
            boolean single = selected.size() == 1 && !result.ambiguous();
            showProfile.setEnabled(single);
            updateOpen.run();
            editTags.setEnabled(!selected.isEmpty() && selected.stream().noneMatch(ConnectionInventory.Result::ambiguous));
            metadata.setEnabled(single);
        });
        var availability = new javax.swing.Timer(250, event -> updateOpen.run());
        dialog.addWindowListener(new java.awt.event.WindowAdapter() {
            @Override public void windowOpened(java.awt.event.WindowEvent event) { availability.start(); }
            @Override public void windowClosed(java.awt.event.WindowEvent event) { availability.stop(); }
        });
        showProfile.addActionListener(event -> choose.run());
        openProfile.addActionListener(event -> {
            var result = results.getSelectedValue();
            if (result != null && actions.open().test(result)) {
                dialog.dispose();
            } else {
                search.refresh();
                status.setText("Choose a current profile to try opening the session again.");
            }
        });
        metadata.addActionListener(event -> {
            var result = results.getSelectedValue();
            if (result == null) {
                return;
            }
            var text = new javax.swing.JTextArea(profileDetails(result), 10, 55);
            text.setEditable(false);
            text.setLineWrap(true);
            text.setWrapStyleWord(true);
            text.setCaretPosition(0);
            ResizableOptionPane.showMessageDialog(dialog, new JScrollPane(text), "Profile Details",
                    javax.swing.JOptionPane.PLAIN_MESSAGE);
        });
        editTags.addActionListener(event -> {
            if (actions.editTags().apply(results.getSelectedValuesList(), dialog)) {
                search.refresh();
            }
        });
        manageTags.addActionListener(event -> {
            actions.manageTags().accept(dialog);
            search.refresh();
        });
        options.addActionListener(event -> search.viewActions());
        clearView.addActionListener(event -> search.apply(InventoryQuery.empty(), null, " ", false));
        close.addActionListener(event -> dialog.dispose());
        Runnable openSelected = () -> openProfile.doClick(0);
        query.addActionListener(event -> openSelected.run());
        dialog.getRootPane().setDefaultButton(openProfile);
        bind(query, JComponent.WHEN_FOCUSED, KeyEvent.VK_DOWN, "next-profile", () -> move(results, 1));
        bind(query, JComponent.WHEN_FOCUSED, KeyEvent.VK_UP, "previous-profile", () -> move(results, -1));
        bind(results, JComponent.WHEN_FOCUSED, KeyEvent.VK_ENTER, "open-profile", openSelected);
        results.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override
            public void mouseClicked(java.awt.event.MouseEvent event) {
                int row = results.locationToIndex(event.getPoint());
                if (event.getClickCount() == 2 && javax.swing.SwingUtilities.isLeftMouseButton(event)
                        && row >= 0 && results.getCellBounds(row, row).contains(event.getPoint())) openSelected.run();
            }
        });
        bind(dialog.getRootPane(), JComponent.WHEN_IN_FOCUSED_WINDOW, KeyEvent.VK_ESCAPE, "close-inventory", dialog::dispose);

        var view = new JPanel(new MigLayout("insets 12, fill, hidemode 3", "[][grow]", "[][][grow][][][]"));
        view.add(queryLabel);
        view.add(query, "growx, wrap");
        view.add(filterLabel);
        view.add(filterTag, "growx, wrap");
        var scope = new JPanel(new MigLayout("insets 0, fillx", "[grow][][]", "[]"));
        scope.add(viewFilter, "growx, wmin 0");
        scope.add(metadata);
        scope.add(clearView);
        view.add(scope, "span, growx, wrap, hidemode 3");
        view.add(scroll, "span, grow, wrap");
        view.add(unavailable, "span, growx, wmin 0, wrap");
        view.add(status, "span, growx, wmin 0, wrap");
        var buttons = new JPanel(new MigLayout("insets 0, fillx", "[][grow][][][]", ""));
        buttons.add(options);
        buttons.add(showProfile, "skip");
        buttons.add(close);
        buttons.add(openProfile);
        view.add(buttons, "span, right, growx");
        dialog.setContentPane(view);
        dialog.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
        search.refresh();
        dialog.pack();
        dialog.setLocationRelativeTo(owner);
        dialog.setVisible(true);
        query.requestFocusInWindow();
    }

    private record TagChoice(String id, String label) {
        @Override public String toString() { return label; }
    }

    private static void menuItem(javax.swing.JPopupMenu menu, String label, Runnable action) {
        var item = new javax.swing.JMenuItem(label);
        item.addActionListener(event -> action.run());
        menu.add(item);
    }

    private static String profileDetails(ConnectionInventory.Result result) {
        var detail = new StringBuilder(result.name()).append('\n').append(result.provenance())
                .append('\n').append(result.destination()).append('\n');
        if (!result.inheritedTagOrigins().isEmpty()) {
            detail.append("\nTags inherited from: ").append(String.join(", ", result.inheritedTagOrigins())).append('\n');
        }
        for (var facet : cz.auderis.audatty.settings.InventoryFacet.values()) {
            var effective = result.facets().effective(facet);
            var source = result.facets().source(facet);
            detail.append('\n').append(facet.id()).append(": ").append(describeFacet(effective));
            if (effective != source && source.origin() != cz.auderis.audatty.settings.InventoryFacets.Origin.NONE) {
                detail.append("\n  Source value: ").append(describeFacet(source));
            }
        }
        return detail.toString();
    }

    private static String describeFacet(cz.auderis.audatty.settings.InventoryFacets.Observation observation) {
        var state = observation.state().name().toLowerCase(java.util.Locale.ROOT);
        if (observation.value() == null) {
            return state + (observation.origin() == cz.auderis.audatty.settings.InventoryFacets.Origin.SOURCE ? " · source" : "");
        }
        return String.join(", ", observation.value().serializedValues()) + " · " + state + " · "
                + observation.origin().name().toLowerCase(java.util.Locale.ROOT);
    }

    private static void populate(JList<ConnectionInventory.Result> results, JLabel status, ConnectionInventory inventory,
                                 InventoryQuery query, List<ConnectionInventory.Result> matches) {
        var keys = results.getSelectedValuesList().stream().map(ConnectionInventory.Result::key).collect(java.util.stream.Collectors.toSet());
        results.setListData(matches.toArray(ConnectionInventory.Result[]::new));
        if (matches.isEmpty()) {
            status.setText(inventory.hasUnresolvedReferences(query) ? "This filter references an unavailable choice. Edit the filters or clear the view."
                    : query.equals(InventoryQuery.empty()) ? "No saved connections." : "No matching saved connections.");
        } else {
            int[] indexes = java.util.stream.IntStream.range(0, matches.size())
                    .filter(index -> keys.contains(matches.get(index).key())).toArray();
            results.setSelectedIndices(indexes.length == 0 ? new int[]{0} : indexes);
            results.ensureIndexIsVisible(results.getSelectedIndex());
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
