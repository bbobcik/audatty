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
                contribution("group.main", "General", 10, "group.identity", "Group identity", ConfigurationScopes.internalGroupsOnly()),
                contribution("group.authentication", "Authentication", 20, "group.authentication", "Authentication inheritance", ConfigurationScopes.internalGroupsOnly()),
                contribution("group.visual", "Appearance", 30, "group.visual", "Visual inheritance", ConfigurationScopes.internalGroupsOnly()),
                contribution("group.shell", "Terminal", 40, "group.shell", "Shell integration inheritance", ConfigurationScopes.internalGroupsOnly()),
                contribution("group.timeout", "Shell Timeout", 45, "group.timeout", "Shell timeout", ConfigurationScopes.internalGroupsOnly()),
                contribution("group.notifications", "Notifications", 46, "group.notifications", "Notification policy", ConfigurationScopes.internalGroupsOnly()),
                contribution("group.sequences", "Input Sequences", 50, "group.sequences", "Group input sequences", ConfigurationScopes.internalGroupsOnly()),
                contribution("group.variables", "Snippet Variables", 55, "group.variables", "Group snippet variables", ConfigurationScopes.internalGroupsOnly()),
                contribution("virtual-group.overview", "Overview", 10, "virtual-group.overview", "Virtual source overview", ConfigurationScopes.virtualGroupsOnly()),
                contribution("server.access", "AI Access", 80, "server.access", "AI access", ConfigurationScopes.internalServersOnly()),
                contribution("server.effective", "Effective settings", 90, "server.effective", "Effective settings",
                        Set.of(cz.auderis.audatty.settings.ConfigurationScope.INTERNAL_SERVER, cz.auderis.audatty.settings.ConfigurationScope.VIRTUAL_SERVER)),
                contribution("server.variables", "Snippet Variables", 70, "server.variables", "Saved snippet variables",
                        Set.of(cz.auderis.audatty.settings.ConfigurationScope.INTERNAL_SERVER, cz.auderis.audatty.settings.ConfigurationScope.VIRTUAL_SERVER)),
                contribution("server.connection", "Connection", 20, "server.connection", "Connection identity", ConfigurationScopes.internalServersOnly()),
                contribution("server.authentication", "Authentication", 30, "server.authentication", "Authentication", ConfigurationScopes.internalServersOnly()),
                contribution("server.network", "SSH", 40, "server.network", "Network behavior", ConfigurationScopes.internalServersOnly()),
                contribution("server.shell", "Terminal", 50, "server.shell", "Shell integration", ConfigurationScopes.internalServersOnly()),
                contribution("server.timeout", "Shell Timeout", 55, "server.timeout", "Shell timeout", ConfigurationScopes.internalServersOnly()),
                contribution("server.visual", "Appearance", 45, "server.visual", "Visual", ConfigurationScopes.internalServersOnly()),
                contribution("server.sequences", "Input Sequences", 65, "server.sequences", "Connection input sequences", ConfigurationScopes.internalServersOnly()),
                contribution("server.notifications", "Notifications", 61, "server.notifications", "Notification policy", ConfigurationScopes.internalServersOnly()),
                contribution("virtual-server.main", "Connection", 10, "virtual-server.summary", "Virtual server summary", ConfigurationScopes.virtualServersOnly()),
                contribution("virtual-server.shell", "Terminal", 50, "virtual-server.shell", "Terminal overlay", ConfigurationScopes.virtualServersOnly()),
                contribution("virtual-server.notifications", "Notifications", 61, "virtual-server.notifications", "Notification policy", ConfigurationScopes.virtualServersOnly()),
                contribution("virtual-server.sequences", "Input Sequences", 65, "virtual-server.sequences", "Connection input sequences", ConfigurationScopes.virtualServersOnly()),
                contribution("virtual-server.timeout", "Shell Timeout", 55, "virtual-server.timeout", "Shell timeout overlay", ConfigurationScopes.virtualServersOnly()),
                contribution("virtual-server.visual", "Appearance", 45, "virtual-server.visual", "Visual overlay", ConfigurationScopes.virtualServersOnly()));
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
