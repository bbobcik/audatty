package cz.auderis.audatty.app.config;

import javax.swing.JComponent;
import java.util.List;
import java.util.function.Function;

/**
 * Immutable tab contribution backed by a component factory.
 */
public record SimpleConfigurationTabContribution(
        String id,
        String title,
        int order,
        List<SettingsGroupDescriptor> groups,
        Function<ConfigurationEditorContext, JComponent> factory
) implements ConfigurationTabContribution {

    public SimpleConfigurationTabContribution {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("Configuration tab id must be specified");
        }
        if (title == null || title.isBlank()) {
            throw new IllegalArgumentException("Configuration tab title must be specified");
        }
        if (groups == null || groups.isEmpty()) {
            throw new IllegalArgumentException("Configuration tab must contain at least one settings group");
        }
        groups = List.copyOf(groups);
        if (factory == null) {
            throw new IllegalArgumentException("Configuration tab factory must be specified");
        }
    }

    @Override
    public JComponent create(ConfigurationEditorContext context) {
        return factory.apply(context);
    }
}
