package cz.auderis.audatty.app.gui.config;

import cz.auderis.audatty.settings.InheritableAuthenticationSettings;
import cz.auderis.audatty.settings.DisplayAppearanceProfile;
import cz.auderis.audatty.settings.InheritableTerminalPreferences;
import cz.auderis.audatty.settings.SavedServerProfile;

import java.util.function.UnaryOperator;
import java.util.List;

/** Immutable settings candidate shared by all forms in one editor. */
public sealed interface ConfigurationDraft {
    List<DisplayAppearanceProfile> displayAppearances();

    record Profile(SavedServerProfile value, List<DisplayAppearanceProfile> displayAppearances) implements ConfigurationDraft {
        public Profile {
            displayAppearances = List.copyOf(displayAppearances);
        }
    }

    record Group(String name, InheritableAuthenticationSettings authentication,
                 InheritableTerminalPreferences terminal, List<DisplayAppearanceProfile> displayAppearances)
            implements ConfigurationDraft {
        public Group {
            displayAppearances = List.copyOf(displayAppearances);
        }
    }

    default ConfigurationDraft editProfile(UnaryOperator<SavedServerProfile> edit) {
        return new Profile(edit.apply(((Profile) this).value()), displayAppearances());
    }

    default ConfigurationDraft editTerminal(UnaryOperator<InheritableTerminalPreferences> edit) {
        return switch (this) {
            case Profile(var profile, var rows) -> new Profile(profile.withTerminalPreferences(edit.apply(profile.terminalPreferences())), rows);
            case Group(var name, var authentication, var terminal, var rows) -> new Group(name, authentication, edit.apply(terminal), rows);
        };
    }

    default ConfigurationDraft editDisplayAppearances(List<DisplayAppearanceProfile> rows) {
        return switch (this) {
            case Profile(var profile, _) -> new Profile(profile, rows);
            case Group(var name, var authentication, var terminal, _) -> new Group(name, authentication, terminal, rows);
        };
    }
}
