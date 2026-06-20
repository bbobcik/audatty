package cz.auderis.audatty.app;

import cz.auderis.audatty.settings.McpAuthorizationMode;
import cz.auderis.corusco.annotations.form.CheckBox;
import cz.auderis.corusco.annotations.form.CoruscoForm;
import cz.auderis.corusco.annotations.form.RadioGroup;
import cz.auderis.corusco.annotations.form.TextField;
import cz.auderis.corusco.annotations.validation.IntRange;
import cz.auderis.corusco.annotations.validation.Regex;
import cz.auderis.corusco.annotations.validation.Required;

/**
 * Corusco form source for MCP application preferences.
 */
@CoruscoForm(id = "preferences/application/mcp")
record ApplicationMcpPreferencesEdit(
        @CheckBox boolean enabled,
        @TextField
        @Required
        @Regex("127\\.0\\.0\\.1")
        @CoruscoForm.ComponentState
        @CoruscoForm.DependsOn(field = "enabled", values = "true")
        String bindAddress,
        @TextField
        @Required
        @IntRange(min = 1, max = 65_535)
        @CoruscoForm.ComponentState
        @CoruscoForm.DependsOn(field = "enabled", values = "true")
        int port,
        @RadioGroup
        @CoruscoForm.ComponentState
        @CoruscoForm.DependsOn(field = "enabled", values = "true")
        McpAuthorizationMode authorizationMode,
        @TextField
        @CoruscoForm.ComponentState
        @CoruscoForm.DependsOn(field = "enabled", values = "true")
        @CoruscoForm.DependsOn(
                field = "authorizationMode",
                values = "TOKEN",
                effect = CoruscoForm.DependencyEffect.VISIBLE)
        String accessToken,
        @TextField
        @Required
        @CoruscoForm.ComponentState
        @CoruscoForm.DependsOn(field = "enabled", values = "true")
        @CoruscoForm.DependsOn(
                field = "authorizationMode",
                values = "TOKEN",
                effect = CoruscoForm.DependencyEffect.VISIBLE)
        String accessTokenHttpHeader
) {
}
