package cz.auderis.audatty.app.config;

import cz.auderis.audatty.settings.ConfigurationScope;

import javax.swing.JTabbedPane;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * Builds tabbed configuration panels from validated tab contributions.
 */
public final class ConfigurationPanelAssembler {

    /**
     * Builds a tabbed panel for the supplied target and tab contributions.
     */
    public JTabbedPane assemble(ConfigurationEditorContext context, List<ConfigurationTabContribution> contributions) {
        JTabbedPane tabs = new JTabbedPane();
        contributions.stream()
                .sorted(Comparator.comparing(ConfigurationTabContribution::id))
                .peek(this::validate)
                .filter(contribution -> contribution.appliesTo(context.target()))
                .forEach(contribution -> tabs.addTab(contribution.title(), contribution.create(context)));
        return tabs;
    }

    private void validate(ConfigurationTabContribution contribution) {
        Set<ConfigurationScope> expectedScopes = contribution.groups().getFirst().scopes();
        boolean mixedScopes = contribution.groups().stream()
                .map(SettingsGroupDescriptor::scopes)
                .anyMatch(scopes -> !scopes.equals(expectedScopes));
        if (mixedScopes) {
            throw new IllegalArgumentException("Configuration tab '" + contribution.id() + "' mixes settings group scopes");
        }
    }
}
