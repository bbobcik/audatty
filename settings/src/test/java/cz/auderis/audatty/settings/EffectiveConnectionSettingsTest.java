package cz.auderis.audatty.settings;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Provides effective connection settings test behavior for persisted settings code.
 */

class EffectiveConnectionSettingsTest {

    @ParameterizedTest
    @CsvSource(textBlock = """
            server-value, group-value, root-value, app-value, server-value
            ,            group-value, root-value, app-value, group-value
            ,            ,           root-value, app-value, root-value
            ,            ,           ,          app-value, app-value
            """)
    void shouldResolveFirstAvailableInheritedFontFamily(
            String serverFont,
            String groupFont,
            String rootFont,
            String applicationFont,
            String expectedFont
    ) {
        // Given
        ApplicationSettings applicationSettings = new ApplicationSettings(
                "Audatty",
                "",
                22,
                "",
                "",
                1_000,
                new TerminalPreferences(
                        applicationFont,
                        14,
                        TerminalThemeName.DARK,
                        CursorStyle.BLOCK,
                        1_000,
                        PastePolicy.CONFIRM_MULTILINE));
        ConnectionGroup root = group("root", rootFont);
        ConnectionGroup parent = group("parent", groupFont);
        SavedServerProfile server = new SavedServerProfile(
                "server",
                "Server",
                "host",
                22,
                "user",
                SavedServerAuthentication.PASSWORD,
                "",
                "",
                new InheritableTerminalPreferences(serverFont, null, null, null, null, null, null, null, null, null));

        // When
        EffectiveConnectionSettings effective = EffectiveConnectionSettings.resolve(applicationSettings, List.of(root, parent), server);

        // Then
        assertThat(effective.terminalPreferences()
                            .fontFamily()).isEqualTo(expectedFont);
    }

    /**
     * Coordinates the group helper behavior for the surrounding workflow.
     */
    private static ConnectionGroup group(String id, String fontFamily) {
        return new ConnectionGroup(
                id,
                id,
                new InheritableTerminalPreferences(fontFamily, null, null, null, null, null, null, null, null, null),
                List.of(),
                List.of());
    }

    @ParameterizedTest
    @CsvSource(nullValues = "NULL", textBlock = """
            PUBLIC_KEY, NULL,       PASSWORD,  PUBLIC_KEY
            NULL,       PUBLIC_KEY, PASSWORD,  PUBLIC_KEY
            NULL,       NULL,       PASSWORD,  PASSWORD
            """)
    void shouldResolveFirstAvailableInheritedAuthentication(
            SavedServerAuthentication serverAuthentication,
            SavedServerAuthentication groupAuthentication,
            SavedServerAuthentication rootAuthentication,
            SavedServerAuthentication expectedAuthentication
    ) {
        // Given
        ApplicationSettings applicationSettings = ApplicationSettings.defaults();
        ConnectionGroup root = groupWithAuthentication("root", rootAuthentication, "");
        ConnectionGroup parent = groupWithAuthentication("parent", groupAuthentication, "");
        SavedServerProfile server = new SavedServerProfile(
                "server",
                "Server",
                "host",
                22,
                "user",
                serverAuthentication,
                "",
                "",
                InheritableTerminalPreferences.empty());

        // When
        EffectiveConnectionSettings effective = EffectiveConnectionSettings.resolve(applicationSettings, List.of(root, parent), server);

        // Then
        assertThat(effective.authentication()).isEqualTo(expectedAuthentication);
    }

    private static ConnectionGroup groupWithAuthentication(
            String id,
            SavedServerAuthentication authentication,
            String privateKeyFile
    ) {
        return new ConnectionGroup(
                id,
                id,
                InheritableTerminalPreferences.empty(),
                new InheritableAuthenticationSettings(authentication, privateKeyFile),
                List.of(),
                List.of());
    }

    @ParameterizedTest
    @CsvSource(nullValues = "NULL", textBlock = """
            '#330000', NULL,      '#330000'
            NULL,      '#002244', '#002244'
            NULL,      NULL,      '#101010'
            """)
    void shouldResolveFirstAvailableInheritedTerminalBorderColor(
            String serverColor,
            String groupColor,
            String expectedColor
    ) {
        // Given
        ApplicationSettings applicationSettings = new ApplicationSettings(
                "Audatty",
                "",
                22,
                "",
                "",
                1_000,
                new TerminalPreferences(
                        "Monospaced",
                        14,
                        TerminalThemeName.DARK,
                        CursorStyle.BLOCK,
                        1_000,
                        PastePolicy.CONFIRM_MULTILINE,
                        "#101010",
                        2,
                        null,
                        null));
        ConnectionGroup parent = new ConnectionGroup(
                "parent",
                "parent",
                new InheritableTerminalPreferences(null, null, null, null, null, null, groupColor, null, null, null),
                List.of(),
                List.of());
        SavedServerProfile server = new SavedServerProfile(
                "server",
                "Server",
                "host",
                22,
                "user",
                SavedServerAuthentication.PASSWORD,
                "",
                "",
                new InheritableTerminalPreferences(null, null, null, null, null, null, serverColor, null, null, null));

        // When
        EffectiveConnectionSettings effective = EffectiveConnectionSettings.resolve(applicationSettings, List.of(parent), server);

        // Then
        assertThat(effective.terminalPreferences()
                            .borderColor()).isEqualTo(expectedColor);
    }

    @ParameterizedTest
    @CsvSource(textBlock = """
            server-parser, group-parser, vt-xterm, server-parser
            ,             group-parser, vt-xterm, group-parser
            ,             ,            vt-xterm, vt-xterm
            """)
    void shouldResolveFirstAvailableInheritedParserPluginId(
            String serverParser,
            String groupParser,
            String applicationParser,
            String expectedParser
    ) {
        // Given
        ApplicationSettings applicationSettings = new ApplicationSettings(
                "Audatty",
                "",
                22,
                "",
                "",
                1_000,
                new TerminalPreferences(
                        "Monospaced",
                        14,
                        TerminalThemeName.DARK,
                        CursorStyle.BLOCK,
                        FontRenderingMode.ANTIALIAS,
                        1_000,
                        PastePolicy.CONFIRM_MULTILINE,
                        null,
                        null,
                        null,
                        null,
                        applicationParser));
        ConnectionGroup parent = new ConnectionGroup(
                "parent",
                "parent",
                new InheritableTerminalPreferences(null, null, null, null, null, null, null, null, null, null, null, groupParser),
                List.of(),
                List.of());
        SavedServerProfile server = new SavedServerProfile(
                "server",
                "Server",
                "host",
                22,
                "user",
                SavedServerAuthentication.PASSWORD,
                "",
                "",
                new InheritableTerminalPreferences(null, null, null, null, null, null, null, null, null, null, null, serverParser));

        // When
        EffectiveConnectionSettings effective = EffectiveConnectionSettings.resolve(applicationSettings, List.of(parent), server);

        // Then
        assertThat(effective.terminalPreferences()
                            .parserPluginId()).isEqualTo(expectedParser);
    }
}
