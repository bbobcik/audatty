package cz.auderis.audatty.app.gui.connection;

import cz.auderis.audatty.app.diagnostics.OperationDiagnostics;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.DefaultComboBoxModel;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.util.function.Supplier;
import java.util.function.BiFunction;
import java.util.List;
import cz.auderis.audatty.settings.TagDefinition;
import cz.auderis.audatty.settings.InventoryQuery;
import cz.auderis.audatty.settings.SavedInventoryView;
import cz.auderis.audatty.settings.ViewOrganization;
import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import org.slf4j.Logger;
import java.util.HashMap;
import java.util.Map;

/** Owns inventory search revisions, filters, and saved-view actions for one dialog. */
final class ConnectionInventorySearch implements DocumentListener {
    record Sources(Supplier<ConnectionInventory> capture, Supplier<List<TagDefinition>> tags,
                   Supplier<ViewOrganization> views, BiFunction<JDialog, InventoryQuery, InventoryQuery> editFilter,
                   BiFunction<JDialog, ViewOrganization, Boolean> saveViews) { }

    private final Sources actions;
    private final JDialog dialog;
    private final JTextField query;
    private final JList<ConnectionInventory.Result> results;
    private final JLabel status;
    private final JComboBox<TagChoice> filterTag;
    private final JLabel viewFilter;
    private final javax.swing.JPanel scope;
    private final Runnable onSearchStarted;
    private final Logger log;
    private final Map<String, TagDefinition> renderTags = new HashMap<>();
    private ConnectionInventory inventory;
    private InventoryQuery criteria = InventoryQuery.empty();
    private String currentView;
    private boolean favorites;
    private javax.swing.SwingWorker<List<ConnectionInventory.Result>, Void> matching;
    private long searchRevision;

    ConnectionInventorySearch(Sources actions, JDialog dialog, JTextField query, JList<ConnectionInventory.Result> results,
                              JLabel status, JComboBox<TagChoice> filterTag, JLabel viewFilter, javax.swing.JPanel scope,
                              Runnable onSearchStarted, Logger log) {
        this.actions = actions;
        this.dialog = dialog;
        this.query = query;
        this.results = results;
        this.status = status;
        this.filterTag = filterTag;
        this.viewFilter = viewFilter;
        this.scope = scope;
        this.onSearchStarted = onSearchStarted;
        this.log = log;
    }

    List<TagDefinition> resultTags(ConnectionInventory.Result result) {
        return renderTags.values().stream().filter(tag -> result.tags().contains(tag.id()))
                .sorted(java.util.Comparator.comparing(TagDefinition::label)).toList();
    }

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

    void update() {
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
        onSearchStarted.run();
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
                    status.setText(OperationDiagnostics.report(log,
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

    void apply(InventoryQuery filter, String id, String label, boolean favoritesOnly) {
        criteria = filter;
        currentView = id;
        favorites = favoritesOnly;
        viewFilter.setText(label);
        scope.setVisible(!label.isBlank());
        filterTag.setSelectedIndex(0);
        query.setText(filter.text());
        update();
    }

    void showViewMenu(JButton options, javax.swing.JMenuItem editTags, javax.swing.JMenuItem manageTags) {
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
                    status.setText(OperationDiagnostics.report(log,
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
            var guidance = OperationDiagnostics.report(log,
                    "Save view", "INVALID_VIEW_NAME", "Choose a distinct nonempty view name and try again.");
            ResizableOptionPane.showMessageDialog(dialog, guidance, "Save View", javax.swing.JOptionPane.WARNING_MESSAGE);
        }
    }

    @Override public void insertUpdate(DocumentEvent event) { update(); }
    @Override public void removeUpdate(DocumentEvent event) { update(); }
    @Override public void changedUpdate(DocumentEvent event) { update(); }

    record TagChoice(String id, String label) {
        @Override public String toString() { return label; }
    }

    private static void menuItem(javax.swing.JPopupMenu menu, String label, Runnable action) {
        var item = new javax.swing.JMenuItem(label);
        item.addActionListener(event -> action.run());
        menu.add(item);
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
}
