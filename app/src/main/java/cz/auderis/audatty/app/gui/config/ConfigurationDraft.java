package cz.auderis.audatty.app.gui.config;

import cz.auderis.audatty.settings.InheritableAuthenticationSettings;
import cz.auderis.audatty.settings.InheritableTerminalPreferences;
import cz.auderis.audatty.settings.SavedServerProfile;

import java.util.function.UnaryOperator;

/** Immutable settings candidate shared by all forms in one editor. */
public sealed interface ConfigurationDraft {
    record Profile(SavedServerProfile value) implements ConfigurationDraft { }

    record Group(String name, InheritableAuthenticationSettings authentication,
                 InheritableTerminalPreferences terminal) implements ConfigurationDraft { }

    default ConfigurationDraft editProfile(UnaryOperator<SavedServerProfile> edit) {
        return new Profile(edit.apply(((Profile) this).value()));
    }

    default ConfigurationDraft editTerminal(UnaryOperator<InheritableTerminalPreferences> edit) {
        return switch (this) {
            case Profile(var profile) -> new Profile(profile.withTerminalPreferences(edit.apply(profile.terminalPreferences())));
            case Group(var name, var authentication, var terminal) -> new Group(name, authentication, edit.apply(terminal));
        };
    }
}
