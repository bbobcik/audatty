package cz.auderis.audatty.app.gui.connection;

import cz.auderis.audatty.app.gui.GuiPalette;
import cz.auderis.audatty.settings.PlatformCatalog;
import cz.auderis.audatty.settings.PlatformCatalog.Platform;
import cz.auderis.audatty.settings.PlatformCatalog.VersionState;
import cz.auderis.audatty.settings.TagPlatform;
import java.util.Objects;
import java.util.Optional;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;

/** The platform and version inputs of a tag. */
final class TagPlatformFields {
    /** A choice without a platform is either "None" or a stored value that this version keeps as it is. */
    private record Item(Platform platform, TagPlatform kept, String text) {
        @Override public String toString() { return text; }
    }

    final JComboBox<Item> platform = new JComboBox<>();
    final JTextField version = new JTextField(12);
    private final JLabel hint = new JLabel(" ");
    private final JTextField suggestedName;
    private String suggestion = "";

    /** @param suggestedName the name field to fill in while the user has not typed a name, or null to leave names alone */
    TagPlatformFields(TagPlatform stored, JTextField suggestedName) {
        this.suggestedName = suggestedName;
        platform.addItem(new Item(null, null, "None"));
        for (var candidate : Platform.values()) platform.addItem(new Item(candidate, null, candidate.label()));
        if (stored != null) {
            if (PlatformCatalog.recognizes(stored)) {
                var known = PlatformCatalog.find(stored.id()).orElseThrow();
                select(known);
                version.setText(Objects.requireNonNullElse(stored.version(), ""));
            } else {
                var description = "Unrecognized platform: " + Objects.requireNonNullElse(stored.id(), "")
                        + " " + Objects.requireNonNullElse(stored.version(), "");
                var item = new Item(null, stored, description.strip());
                platform.addItem(item);
                platform.setSelectedItem(item);
                version.setText(stored.version());
            }
        }
        refresh();
        platform.addActionListener(event -> {
            version.setText("");
            refresh();
            suggest();
        });
        version.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent event) { suggest(); }
            @Override public void removeUpdate(DocumentEvent event) { suggest(); }
            @Override public void changedUpdate(DocumentEvent event) { suggest(); }
        });
    }

    /** Adds both inputs to a form with a caption column and a growing field column. */
    void addTo(JPanel form) {
        add(form, "Platform", platform);
        add(form, "Version", version);
        hint.setForeground(GuiPalette.SECONDARY.on(form));
        form.add(hint, "skip, wrap");
    }

    void select(Platform chosen) {
        for (int i = 0; i < platform.getItemCount(); i++) {
            var item = platform.getItemAt(i);
            if (item.platform() == chosen && item.kept() == null) {
                platform.setSelectedIndex(i);
                return;
            }
        }
    }

    TagPlatform value() {
        var item = selected();
        if (item.platform() == null) return item.kept();
        String typed = item.platform().versionExample().isPresent() ? version.getText().strip() : "";
        return new TagPlatform(item.platform().id(), typed.isEmpty() ? null : typed);
    }

    /** Why the inputs cannot be saved, with what to enter instead. */
    Optional<String> problem() {
        var chosen = selected().platform();
        if (chosen == null || PlatformCatalog.versionState(value()) != VersionState.MALFORMED) return Optional.empty();
        return Optional.of("Enter a version such as " + chosen.versionExample().orElseThrow() + " for " + chosen.label()
                + ", or leave it empty.");
    }

    private Item selected() {
        return platform.getItemAt(platform.getSelectedIndex());
    }

    private void refresh() {
        var example = Optional.ofNullable(selected().platform()).flatMap(Platform::versionExample);
        version.setEnabled(example.isPresent());
        hint.setText(example.map(text -> "Optional, for example " + text).orElse(" "));
        version.getAccessibleContext().setAccessibleDescription(hint.getText().strip());
    }

    private void suggest() {
        if (suggestedName == null || !(suggestedName.getText().isBlank() || suggestedName.getText().equals(suggestion))) return;
        var value = value();
        suggestion = value == null ? ""
                : PlatformCatalog.recognizes(value) ? PlatformCatalog.label(value)
                : selected().platform().label();
        suggestedName.setText(suggestion);
    }

    private static void add(JPanel form, String caption, JComponent field) {
        var label = new JLabel(caption);
        label.setLabelFor(field);
        form.add(label);
        form.add(field, "growx, wrap");
    }
}
