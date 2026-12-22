package cz.auderis.audatty.app.gui.connection;

import cz.auderis.audatty.app.gui.HelpSurfaces;
import cz.auderis.audatty.app.diagnostics.OperationDiagnostics;

import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import cz.auderis.audatty.settings.InventoryQuery;
import cz.auderis.audatty.settings.InventoryRow;
import cz.auderis.audatty.settings.NamedTagPredicate;
import cz.auderis.audatty.settings.OrganizationSettings;
import cz.auderis.audatty.settings.TagDefinition;
import cz.auderis.audatty.settings.TagReference;
import cz.auderis.audatty.settings.ViewOrganization;
import cz.auderis.audatty.settings.ViewOrganization.ReferenceRepair;
import cz.auderis.audatty.settings.ViewOrganization.ReferenceUse;
import net.miginfocom.swing.MigLayout;
import org.slf4j.LoggerFactory;

import javax.swing.DefaultListCellRenderer;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import java.awt.Component;
import java.awt.Dimension;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiPredicate;
import java.util.stream.Collectors;

/** Reviews hierarchy changes, edits named predicates, and repairs references before deletion. */
public final class TagRelationshipsDialog {
    private TagRelationshipsDialog() { }

    public static ViewOrganization edit(Component owner, OrganizationSettings organization, ViewOrganization views,
                                 List<InventoryRow> rows, BiPredicate<InventoryQuery, InventoryRow> textMatches) {
        var actions = new ArrayList<String>();
        if (!organization.tags().isEmpty()) {
            actions.add("Set Tag Parent…");
        }
        actions.add("New Predicate…");
        if (!views.namedPredicates().isEmpty()) {
            actions.add("Edit Predicate…");
            actions.add("Delete Predicate…");
        }
        actions.add("Cancel");
        int selected = ResizableOptionPane.showOptionDialog(owner, HelpSurfaces.withHelp("Nest one tag under another, or define a predicate:\n"
                + "a named combination of tags that saved views can filter by.", "tags.relationships"),
                "Tag Relationships", JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE, null,
                actions.toArray(), actions.getFirst());
        if (selected < 0) {
            return null;
        }
        try {
            return switch (actions.get(selected)) {
                case "Set Tag Parent…" -> editParent(owner, organization, views, rows, textMatches);
                case "New Predicate…" -> editPredicate(owner, organization, views, null);
                case "Edit Predicate…", "Delete Predicate…" -> {
                    var predicate = selectPredicate(owner, views);
                    if (predicate == null) {
                        yield null;
                    }
                    yield actions.get(selected).equals("Edit Predicate…")
                            ? editPredicate(owner, organization, views, predicate)
                            : repairRemoval(owner, organization, views, TagReference.Kind.PREDICATE, predicate.id());
                }
                default -> null;
            };
        } catch (IllegalArgumentException exception) {
            showError(owner, exception.getMessage());
            return null;
        }
    }

    private static ViewOrganization editParent(Component owner, OrganizationSettings organization, ViewOrganization views,
                                               List<InventoryRow> rows, BiPredicate<InventoryQuery, InventoryRow> textMatches) {
        var tag = ConnectionTagDialog.select(owner, organization.tags(), "Set Tag Parent");
        if (tag == null) {
            return null;
        }
        return editParent(owner, organization, views, rows, textMatches, tag);
    }

    public static ViewOrganization editParent(Component owner, OrganizationSettings organization, ViewOrganization views,
                                       List<InventoryRow> rows, BiPredicate<InventoryQuery, InventoryRow> textMatches,
                                       TagDefinition tag) {
        var parents = tagChoices(organization.tags(), Set.of(tag.id()));
        parents.addFirst(new Choice(null, "Top level"));
        var currentParent = views.tagParents().get(tag.id());
        var parent = select(owner, "Set Tag Parent", "Parent for " + tag.label(), parents, currentParent);
        if (parent == null || java.util.Objects.equals(currentParent, parent.id())) {
            return null;
        }
        var preview = views.previewParent(tag.id(), parent.id(), tagIds(organization), rows, textMatches);
        var affectedRows = preview.affectedProfiles().stream()
                .map(key -> key.sourceId() + " / " + key.profileId()).toList();
        var affectedViews = views.views().stream()
                .filter(view -> preview.affectedViews().contains(view.id())).map(view -> view.label()).toList();
        var form = new JPanel(new MigLayout("insets 0, fill", "[grow,fill][grow,fill]", "[][][grow,fill]"));
        form.add(plainLabel("Move " + tag.label() + " under " + parent.label() + "?"), "span, wrap");
        form.add(plainLabel("Affected profiles (" + affectedRows.size() + ")"));
        form.add(plainLabel("Affected saved views (" + affectedViews.size() + ")"), "wrap");
        form.add(reviewList(affectedRows, "Affected profiles"), "grow");
        form.add(reviewList(affectedViews, "Affected saved views"), "grow");
        Object[] options = {"Move Tag", "Cancel"};
        int choice = ResizableOptionPane.showOptionDialog(owner, form, "Review Tag Move",
                JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE, null, options, options[0]);
        return choice == 0 ? preview.candidate() : null;
    }

    private static ViewOrganization editPredicate(Component owner, OrganizationSettings organization,
                                                  ViewOrganization views, NamedTagPredicate initial) {
        String id = initial == null ? UUID.randomUUID().toString() : initial.id();
        var updated = InventoryViewDialog.editPredicate(owner, id, initial, organization, views);
        if (updated == null) {
            return null;
        }
        var candidate = views.withPredicate(updated);
        candidate.validate(tagIds(organization));
        return candidate;
    }

    public static ViewOrganization repairRemoval(Component owner, OrganizationSettings organization, ViewOrganization views,
                                          TagReference.Kind kind, String id) {
        var target = new TagReference(kind, id);
        var pending = new ArrayList<TagReference>();
        var deleting = new LinkedHashSet<TagReference>();
        var decisions = new LinkedHashMap<ReferenceUse, ReferenceRepair>();
        deleting.add(target);
        pending.add(target);
        for (int index = 0; index < pending.size(); index++) {
            var reference = pending.get(index);
            var dependencies = views.dependencies(reference.kind(), reference.id());
            if (dependencies.isEmpty()) {
                continue;
            }
            var repairs = askForRepairs(owner, organization, views, deleting, reference, dependencies);
            if (repairs == null) {
                return null;
            }
            decisions.putAll(repairs);
            repairs.forEach((use, repair) -> {
                if (use.kind() == ViewOrganization.OwnerKind.PREDICATE
                        && repair.action() == ViewOrganization.RepairAction.DELETE_OWNER) {
                    var deletingPredicate = new TagReference(TagReference.Kind.PREDICATE, use.id());
                    if (deleting.add(deletingPredicate)) {
                        pending.add(deletingPredicate);
                    }
                }
            });
        }
        if (!confirmRemoval(owner, organization, views, target, decisions.size())) {
            return null;
        }
        try {
            var candidate = views.removeReference(kind, id, decisions);
            var remainingTagIds = tagIds(organization);
            if (kind == TagReference.Kind.TAG) {
                remainingTagIds.remove(id);
            }
            candidate.validate(remainingTagIds);
            return candidate;
        } catch (IllegalArgumentException exception) {
            showError(owner, exception.getMessage());
            return null;
        }
    }

    private static LinkedHashMap<ReferenceUse, ReferenceRepair> askForRepairs(
            Component owner, OrganizationSettings organization, ViewOrganization views, Set<TagReference> deleting,
            TagReference reference, List<ReferenceUse> dependencies
    ) {
        var form = new JPanel(new MigLayout("insets 8, fillx", "[grow,fill][grow,fill]", ""));
        var selectors = new LinkedHashMap<ReferenceUse, JComboBox<RepairChoice>>();
        for (var use : dependencies) {
            var combo = new JComboBox<>(repairOptions(organization, views, use, deleting).toArray(RepairChoice[]::new));
            var caption = plainLabel(ownerLabel(organization, views, use));
            caption.setLabelFor(combo);
            form.add(caption, "growx");
            form.add(combo, "growx, wrap");
            selectors.put(use, combo);
        }
        var scroll = new JScrollPane(form);
        scroll.setPreferredSize(new Dimension(540, Math.min(280, form.getPreferredSize().height + 20)));
        var message = plainLabel("Choose a repair for each use of " + referenceLabel(organization, views, reference) + ".");
        var title = "Review Dependencies";
        var options = new Object[]{"Continue", "Cancel"};
        while (ResizableOptionPane.showOptionDialog(owner, HelpSurfaces.withHelp(new Object[]{message, scroll}, "tags.relationships"), title,
                JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE, null, options, options[0]) == 0) {
            var selected = new LinkedHashMap<ReferenceUse, ReferenceRepair>();
            selectors.forEach((use, combo) -> {
                var item = (RepairChoice) combo.getSelectedItem();
                if (item.repair() != null) {
                    selected.put(use, item.repair());
                }
            });
            if (selected.size() == dependencies.size()) {
                return selected;
            }
            message.setText("Choose a repair in every row before continuing.");
        }
        return null;
    }

    private static List<RepairChoice> repairOptions(OrganizationSettings organization, ViewOrganization views,
                                                   ReferenceUse use, Set<TagReference> deleting) {
        var options = new ArrayList<RepairChoice>();
        options.add(new RepairChoice("Choose repair…", null));
        boolean child = use.kind() == ViewOrganization.OwnerKind.CHILD_TAG;
        options.add(new RepairChoice(child ? "Move to top level" : "Remove this clause", ReferenceRepair.removeClause()));
        if (!child) {
            options.add(new RepairChoice(use.kind() == ViewOrganization.OwnerKind.VIEW ? "Delete this view" : "Delete this predicate",
                    ReferenceRepair.deleteOwner()));
        }
        TagReference.Kind kind = use.reference().kind();
        var unavailable = deleting.stream().filter(reference -> reference.kind() == kind).map(TagReference::id)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        if (child || use.kind() == ViewOrganization.OwnerKind.PREDICATE && kind == TagReference.Kind.PREDICATE) {
            unavailable.add(use.id());
        }
        var alternatives = kind == TagReference.Kind.TAG ? tagChoices(organization.tags(), unavailable)
                : predicateChoices(views, unavailable);
        for (var alternative : alternatives) {
            options.add(new RepairChoice((child ? "Set parent to " : "Replace with ") + alternative.label(),
                    ReferenceRepair.replaceWith(alternative.id())));
        }
        return options;
    }

    private static boolean confirmRemoval(Component owner, OrganizationSettings organization, ViewOrganization views,
                                           TagReference target, int repairedReferences) {
        var label = plainLabel("Delete " + referenceLabel(organization, views, target) + "?");
        var detail = repairedReferences == 0 ? null : plainLabel("Reviewed dependencies: " + repairedReferences);
        Object[] options = {"Delete", "Cancel"};
        return ResizableOptionPane.showOptionDialog(owner, detail == null ? label : new Object[]{label, detail},
                "Review Deletion", JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE, null, options, options[1]) == 0;
    }

    private static NamedTagPredicate selectPredicate(Component owner, ViewOrganization views) {
        var choice = select(owner, "Select Predicate", "Predicate", predicateChoices(views, Set.of()), null);
        return choice == null ? null : views.namedPredicates().stream()
                .filter(predicate -> predicate.id().equals(choice.id())).findFirst().orElseThrow();
    }

    private static Choice select(Component owner, String title, String label, List<Choice> choices, String selectedId) {
        var selected = choices.stream().filter(choice -> java.util.Objects.equals(choice.id(), selectedId))
                .findFirst().orElse(choices.getFirst());
        return (Choice) ResizableOptionPane.showInputDialog(owner, plainLabel(label), title,
                JOptionPane.PLAIN_MESSAGE, null, choices.toArray(Choice[]::new), selected);
    }

    private static JScrollPane reviewList(List<String> values, String label) {
        var list = new JList<>(values.toArray(String[]::new));
        list.getAccessibleContext().setAccessibleName(label);
        var renderer = new DefaultListCellRenderer();
        renderer.putClientProperty("html.disable", true);
        list.setCellRenderer(renderer);
        var scroll = new JScrollPane(list);
        scroll.setPreferredSize(new Dimension(260, 150));
        return scroll;
    }

    private static Set<String> tagIds(OrganizationSettings organization) {
        return organization.tags().stream().map(TagDefinition::id).collect(Collectors.toCollection(LinkedHashSet::new));
    }

    private static ArrayList<Choice> tagChoices(List<TagDefinition> tags, Set<String> omitted) {
        return tags.stream().filter(tag -> !omitted.contains(tag.id())).map(tag -> new Choice(tag.id(), tag.label()))
                .sorted(Comparator.comparing(Choice::label, String.CASE_INSENSITIVE_ORDER).thenComparing(Choice::id))
                .collect(Collectors.toCollection(ArrayList::new));
    }

    private static List<Choice> predicateChoices(ViewOrganization views, Set<String> omitted) {
        return views.namedPredicates().stream().filter(predicate -> !omitted.contains(predicate.id()))
                .map(predicate -> new Choice(predicate.id(), predicate.label())).toList();
    }

    private static String ownerLabel(OrganizationSettings organization, ViewOrganization views, ReferenceUse use) {
        return switch (use.kind()) {
            case VIEW -> "View — " + use.label();
            case PREDICATE -> "Predicate — " + use.label();
            case CHILD_TAG -> referenceLabel(organization, views, new TagReference(TagReference.Kind.TAG, use.id()));
        };
    }

    private static String referenceLabel(OrganizationSettings organization, ViewOrganization views, TagReference ref) {
        return switch (ref.kind()) {
            case TAG -> organization.tags().stream().filter(tag -> tag.id().equals(ref.id()))
                    .map(tag -> "tag “" + tag.label() + "”").findFirst().orElse(ref.id());
            case PREDICATE -> views.namedPredicates().stream().filter(predicate -> predicate.id().equals(ref.id()))
                    .map(predicate -> "predicate “" + predicate.label() + "”").findFirst().orElse(ref.id());
        };
    }

    private static JLabel plainLabel(String value) {
        var label = new JLabel(value);
        label.putClientProperty("html.disable", true);
        return label;
    }

    private static void showError(Component owner, String message) {
        OperationDiagnostics.report(LoggerFactory.getLogger(TagRelationshipsDialog.class),
                "Edit tag relationships", "INVALID_TAG_RELATIONSHIP", "Review tag and predicate choices, then try again.");
        ResizableOptionPane.showMessageDialog(owner, plainLabel(message), "Tag Relationships", JOptionPane.WARNING_MESSAGE);
    }

    private record Choice(String id, String label) {
        @Override public String toString() { return label; }
    }

    private record RepairChoice(String label, ReferenceRepair repair) {
        @Override public String toString() { return label; }
    }
}
