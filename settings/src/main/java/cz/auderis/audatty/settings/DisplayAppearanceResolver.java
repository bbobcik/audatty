package cz.auderis.audatty.settings;

import cz.auderis.audatty.settings.DisplayAppearanceProfile.DisplayId;
import cz.auderis.audatty.settings.DisplayAppearanceProfile.Scope;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;

/** Resolves display appearance without changing the connection-policy resolver. */
public final class DisplayAppearanceResolver {
    private static final EnumSet<ConnectionSettingField> VISUAL_FIELDS = EnumSet.of(
            ConnectionSettingField.FONT, ConnectionSettingField.FACE, ConnectionSettingField.SIZE,
            ConnectionSettingField.THEME, ConnectionSettingField.CURSOR, ConnectionSettingField.FONT_RENDERING,
            ConnectionSettingField.BORDER_COLOR, ConnectionSettingField.BORDER_SIZE, ConnectionSettingField.TINT_COLOR,
            ConnectionSettingField.TINT_STRENGTH);

    private DisplayAppearanceResolver() {}

    public record Layer(Scope scope, InheritableTerminalPreferences regular) {}
    public record Result(TerminalPreferences preferences, List<Scope> contributingDisplayScopes) {}

    public static Result resolve(TerminalPreferences application, ConfigurationTree tree, List<Layer> layers,
                                 Optional<DisplayId> display) {
        var contributors = new EnumMap<ConnectionSettingField, Scope>(ConnectionSettingField.class);
        var scopes = new LinkedHashSet<Scope>();
        var applicationScope = Scope.application();
        var applicationSnapshot = snapshot(tree, applicationScope, display);
        var effective = application;
        if (applicationSnapshot.isPresent()) {
            effective = applicationSnapshot.orElseThrow().applyTo(effective);
            scopes.add(applicationScope); // Padding is only captured at application scope.
            record(contributors, applicationScope);
        }
        for (var layer : layers) {
            effective = layer.regular().applyTo(effective, contributors::remove);
            var match = snapshot(tree, layer.scope(), display);
            if (match.isPresent()) {
                effective = match.orElseThrow().applyTo(effective);
                record(contributors, layer.scope());
            }
        }
        for (var layer : layers) {
            if (contributors.containsValue(layer.scope())) scopes.add(layer.scope());
        }
        return new Result(effective, List.copyOf(scopes));
    }

    private static void record(EnumMap<ConnectionSettingField, Scope> contributors, Scope scope) {
        VISUAL_FIELDS.forEach(field -> contributors.put(field, scope));
    }

    private static Optional<DisplayAppearanceSnapshot> snapshot(ConfigurationTree tree, Scope scope, Optional<DisplayId> id) {
        return id.flatMap(display -> tree.displayAppearanceProfiles(scope).stream()
                .filter(profile -> profile.display().equals(display)).findFirst().map(DisplayAppearanceProfile::appearance));
    }
}
