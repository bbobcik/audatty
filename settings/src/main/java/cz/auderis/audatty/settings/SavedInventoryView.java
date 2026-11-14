package cz.auderis.audatty.settings;

import java.util.Objects;

/** A locally named finder query with a stable ID. */
public record SavedInventoryView(String id, String label, InventoryQuery query) {
    public SavedInventoryView {
        TagReference.requireId(id);
        label = TagReference.requireLabel(label);
        Objects.requireNonNull(query);
    }
}
