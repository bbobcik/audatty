package cz.auderis.audatty.app.config;

import com.google.inject.Inject;
import cz.auderis.audatty.settings.ConfigurationScope;

import javax.swing.JTabbedPane;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * Builds tabbed configuration panels from validated tab contributions.
 */
public final class ConfigurationPanelAssembler {

    private final Set<ConfigurationTabContribution> contributions;

    public ConfigurationPanelAssembler() {
        this(Set.of());
    }

    @Inject
    public ConfigurationPanelAssembler(Set<ConfigurationTabContribution> contributions) {
        this.contributions = Set.copyOf(contributions);
    }

    /**
     * Builds a tabbed panel for the supplied target from injected tab contributions.
     */
    public JTabbedPane assemble(ConfigurationEditorContext context) {
        return assemble(context, List.copyOf(contributions));
    }

    /**
     * Builds a tabbed panel for the supplied target and explicit tab contributions.
     */
    public JTabbedPane assemble(ConfigurationEditorContext context, List<ConfigurationTabContribution> tabContributions) {
        JTabbedPane tabs = new JTabbedPane();
        tabContributions.stream()
                        .sorted(Comparator.comparingInt(ConfigurationTabContribution::order)
                                          .thenComparing(ConfigurationTabContribution::id))
                        .peek(this::validate)
                        .filter(contribution -> contribution.appliesTo(context.target()))
                        .forEach(contribution -> tabs.addTab(contribution.title(), contribution.create(context)));
        return tabs;
    }

    private void validate(ConfigurationTabContribution contribution) {
        Set<ConfigurationScope> expectedScopes = contribution.groups()
                                                             .getFirst()
                                                             .scopes();
        boolean mixedScopes = contribution.groups()
                                          .stream()
                                          .map(SettingsGroupDescriptor::scopes)
                                          .anyMatch(scopes -> !scopes.equals(expectedScopes));
        if (mixedScopes) {
            throw new IllegalArgumentException("Configuration tab '" + contribution.id() + "' mixes settings group scopes");
        }
    }
}
