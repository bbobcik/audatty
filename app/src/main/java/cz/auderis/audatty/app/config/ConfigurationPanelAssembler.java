package cz.auderis.audatty.app.config;

import com.google.inject.Inject;
import cz.auderis.audatty.settings.ConfigurationScope;

import javax.swing.JTabbedPane;
import javax.swing.JComponent;
import javax.swing.JScrollPane;
import java.awt.Dimension;
import java.util.ArrayList;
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

    /**
     * Builds a modeless editor with one central save/revert button row.
     */
    public ConfigurationEditorPanel assembleEditor(ConfigurationEditorContext context) {
        return assembleEditor(context, List.copyOf(contributions));
    }

    /**
     * Builds a modeless editor for explicit tab contributions.
     */
    public ConfigurationEditorPanel assembleEditor(ConfigurationEditorContext context, List<ConfigurationTabContribution> tabContributions) {
        JTabbedPane tabs = new JTabbedPane(JTabbedPane.TOP, JTabbedPane.SCROLL_TAB_LAYOUT);
        tabs.setMinimumSize(new Dimension(0, 0));
        var model = context.model(ConfigurationTabModel.class);
        List<String> tabIds = new ArrayList<>();
        tabContributions.stream()
                        .sorted(Comparator.comparingInt(ConfigurationTabContribution::order)
                                          .thenComparing(ConfigurationTabContribution::id))
                        .peek(this::validate)
                        .filter(contribution -> contribution.appliesTo(context.target()))
                        .forEach(contribution -> {
                            JComponent content = contribution.create(context);
                            if (!model.isReadOnly(contribution.id())) {
                                var scroll = new JScrollPane(content);
                                scroll.setBorder(null);
                                scroll.setMinimumSize(new Dimension(0, 0));
                                scroll.getVerticalScrollBar().setUnitIncrement(16);
                                content = scroll;
                            }
                            tabs.addTab(contribution.title(), content);
                            tabIds.add(contribution.id());
                        });
        return new ConfigurationEditorPanel(context, tabs, tabIds);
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
