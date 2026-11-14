package cz.auderis.audatty.settings.inventory;

import cz.auderis.audatty.settings.InventoryFacet;

import java.net.Inet6Address;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Direct SSH connection fields and descriptor values from a read-only inventory. */
public record FileInventoryProfile(String id, String name, String host, int port, String account,
                                   Map<String, List<String>> facets, Set<String> invalidFacets) {
    public FileInventoryProfile {
        if (!validText(id) || !validText(name) || !validHost(host) || port < 1 || port > 65_535
                || !(account != null && (account.isEmpty() || validToken(account)))) {
            throw new IllegalArgumentException("Invalid inventory profile");
        }

        var canonicalFacets = new HashMap<String, List<String>>();
        facets.forEach((field, values) -> {
            var descriptor = InventoryFacet.byId(field).orElseThrow(IllegalArgumentException::new);
            if (values.stream().anyMatch(value -> !validText(value))) {
                throw new IllegalArgumentException("Invalid inventory metadata text");
            }
            canonicalFacets.put(field, List.copyOf(descriptor.parseValues(values).serializedValues()));
        });
        facets = Map.copyOf(canonicalFacets);
        invalidFacets = Set.copyOf(invalidFacets);
        for (String field : invalidFacets) {
            if (InventoryFacet.byId(field).isEmpty() || facets.containsKey(field)) {
                throw new IllegalArgumentException("Invalid inventory metadata status");
            }
        }
    }

    static boolean validText(String value) {
        return value != null && !value.isBlank() && value.codePoints().noneMatch(c -> Character.isISOControl(c)
                || c >= Character.MIN_SURROGATE && c <= Character.MAX_SURROGATE);
    }

    private static boolean validToken(String value) {
        return validText(value) && value.codePoints().noneMatch(Character::isWhitespace);
    }

    private static boolean validHost(String host) {
        if (!validToken(host) || host.codePoints().anyMatch(c -> "[]@/\\?#".indexOf(c) >= 0)) {
            return false;
        }
        int scope = host.indexOf('%');
        if (host.indexOf(':') < 0) {
            return scope < 0;
        }
        if (scope == host.length() - 1 || scope >= 0 && host.indexOf('%', scope + 1) >= 0) {
            return false;
        }
        try {
            Inet6Address.ofLiteral(scope < 0 ? host : host.substring(0, scope));
            return true;
        } catch (IllegalArgumentException invalid) {
            return false;
        }
    }
}
