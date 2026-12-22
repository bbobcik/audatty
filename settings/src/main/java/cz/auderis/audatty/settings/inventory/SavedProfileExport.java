package cz.auderis.audatty.settings.inventory;

import cz.auderis.audatty.settings.ConnectionGroup;
import cz.auderis.audatty.settings.InventoryFacet;
import cz.auderis.audatty.settings.SavedServerProfile;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;

/**
 * Projects ticked saved profiles onto the fields an inventory file can hold.
 *
 * <p>Only the ID, name, host, port, optional account and environment mark are copied.
 * Authentication, key paths, commands, forwarding and terminal preferences never leave the settings.</p>
 *
 * @param rejected names of ticked profiles that the format cannot hold
 */
public record SavedProfileExport(List<FileInventoryProfile> profiles, List<String> rejected) {
    public SavedProfileExport {
        profiles = List.copyOf(profiles);
        rejected = List.copyOf(rejected);
    }

    public static SavedProfileExport of(ConnectionGroup root, Set<String> profileIds, boolean includeAccounts,
                                        Function<String, InventoryFacet.Environment> environment) {
        Objects.requireNonNull(root);
        Objects.requireNonNull(profileIds);
        Objects.requireNonNull(environment);
        var profiles = new ArrayList<FileInventoryProfile>();
        var rejected = new ArrayList<String>();
        var pending = new ArrayList<ConnectionGroup>(List.of(root));
        while (!pending.isEmpty()) {
            var group = pending.removeFirst();
            pending.addAll(0, group.groups());
            for (SavedServerProfile saved : group.servers()) {
                if (!profileIds.contains(saved.id())) {
                    continue;
                }
                var mark = environment.apply(saved.id());
                var facets = mark == null || mark == InventoryFacet.Environment.UNSPECIFIED
                        ? Map.<String, List<String>>of()
                        : Map.of(InventoryFacet.ENVIRONMENT.id(), List.of(mark.name()));
                try {
                    profiles.add(new FileInventoryProfile(saved.id(), saved.name(), saved.host(), saved.port(),
                            includeAccounts ? saved.username() : "", facets, Set.of()));
                } catch (IllegalArgumentException unsupported) {
                    rejected.add(saved.name());
                }
            }
        }
        return new SavedProfileExport(profiles, rejected);
    }
}
