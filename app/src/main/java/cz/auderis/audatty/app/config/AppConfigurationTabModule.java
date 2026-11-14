package cz.auderis.audatty.app.config;

import com.google.inject.AbstractModule;
import com.google.inject.multibindings.Multibinder;
import cz.auderis.audatty.settings.ConfigurationScopes;

import java.util.List;
import java.util.Set;

/**
 * Registers Swing configuration tab contributions.
 */
public final class AppConfigurationTabModule extends AbstractModule {

    @Override
    protected void configure() {
        Multibinder<ConfigurationTabContribution> tabs = Multibinder.newSetBinder(binder(), ConfigurationTabContribution.class);
        standardContributions().forEach(contribution -> tabs.addBinding()
                                                            .toInstance(contribution));
    }

    /**
     * Returns the standard tab contribution set used by production DI and lightweight tests.
     */
    public static Set<ConfigurationTabContribution> standardContributions() {
        return Set.of(
                contribution("application.main", "Application", 10, "application.identity", "Application identity", ConfigurationScopes.applicationOnly()),
                contribution("application.visual", "Visual", 20, "application.visual", "Terminal visual defaults", ConfigurationScopes.applicationOnly()),
                contribution("application.shell", "Shell integration", 30, "application.shell", "Shell integration defaults", ConfigurationScopes.applicationOnly()),
                contribution("application.presentation", "Presentation", 40, "application.presentation", "Presentation defaults", ConfigurationScopes.applicationOnly()),
                contribution("application.mcp", "AI integration", 50, "application.mcp", "AI integration", ConfigurationScopes.applicationOnly()),
                contribution("group.main", "Main", 10, "group.identity", "Group identity", ConfigurationScopes.internalGroupsOnly()),
                contribution("group.authentication", "Authentication", 20, "group.authentication", "Authentication inheritance", ConfigurationScopes.internalGroupsOnly()),
                contribution("group.visual", "Visual", 30, "group.visual", "Visual inheritance", ConfigurationScopes.internalGroupsOnly()),
                contribution("group.shell", "Shell integration", 40, "group.shell", "Shell integration inheritance", ConfigurationScopes.internalGroupsOnly()),
                contribution("virtual-group.overview", "Overview", 10, "virtual-group.overview", "Virtual source overview", ConfigurationScopes.virtualGroupsOnly()),
                contribution("server.main", "Main", 10, "server.summary", "Server summary", ConfigurationScopes.internalServersOnly()),
                contribution("server.effective", "Effective settings", 15, "server.effective", "Effective settings",
                        Set.of(cz.auderis.audatty.settings.ConfigurationScope.INTERNAL_SERVER, cz.auderis.audatty.settings.ConfigurationScope.VIRTUAL_SERVER)),
                contribution("server.connection", "Connection", 20, "server.connection", "Connection identity", ConfigurationScopes.internalServersOnly()),
                contribution("server.authentication", "Authentication", 30, "server.authentication", "Authentication", ConfigurationScopes.internalServersOnly()),
                contribution("server.network", "Network", 40, "server.network", "Network behavior", ConfigurationScopes.internalServersOnly()),
                contribution("server.shell", "Shell integration", 50, "server.shell", "Shell integration", ConfigurationScopes.internalServersOnly()),
                contribution("server.presentation", "Presentation", 60, "server.presentation", "Presentation", ConfigurationScopes.internalServersOnly()),
                contribution("server.visual", "Visual", 70, "server.visual", "Visual", ConfigurationScopes.internalServersOnly()),
                contribution("virtual-server.main", "Main", 10, "virtual-server.summary", "Virtual server summary", ConfigurationScopes.virtualServersOnly()),
                contribution("virtual-server.presentation", "Presentation", 60, "virtual-server.presentation", "Presentation overlay", ConfigurationScopes.virtualServersOnly()),
                contribution("virtual-server.visual", "Visual", 70, "virtual-server.visual", "Visual overlay", ConfigurationScopes.virtualServersOnly()));
    }

    private static ConfigurationTabContribution contribution(
            String id,
            String title,
            int order,
            String groupId,
            String groupTitle,
            java.util.Set<cz.auderis.audatty.settings.ConfigurationScope> scopes
    ) {
        return new ModelBackedConfigurationTabContribution(
                id,
                title,
                order,
                List.of(new SettingsGroupDescriptor(groupId, groupTitle, scopes, null)));
    }
}
