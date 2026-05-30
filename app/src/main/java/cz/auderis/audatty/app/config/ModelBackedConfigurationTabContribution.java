package cz.auderis.audatty.app.config;

import javax.swing.JComponent;
import java.util.List;

/**
 * Configuration tab contribution whose metadata is injected and whose data is supplied by the parent model.
 */
public record ModelBackedConfigurationTabContribution(
        String id,
        String title,
        int order,
        List<SettingsGroupDescriptor> groups
) implements ConfigurationTabContribution {

    public ModelBackedConfigurationTabContribution {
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
    }

    @Override
    public JComponent create(ConfigurationEditorContext context) {
        return context.model(ConfigurationTabModel.class)
                      .createTabContent(id, context);
    }
}
