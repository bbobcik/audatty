package cz.auderis.audatty.settings;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.Set;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifies reusable modular configuration scope sets.
 */
class ConfigurationScopesTest {

    @ParameterizedTest
    @CsvSource(textBlock = """
            applicationOnly, APPLICATION
            sessionOnly, SESSION
            internalGroupsOnly, INTERNAL_GROUP
            virtualGroupsOnly, VIRTUAL_GROUP
            internalServersOnly, INTERNAL_SERVER
            virtualServersOnly, VIRTUAL_SERVER
            """)
    void shouldExposeSingleScopeSets(String factoryName, ConfigurationScope expectedScope) {
        // When / Then
        assertThat(scopeSet(factoryName)).containsExactly(expectedScope);
    }

    private Set<ConfigurationScope> scopeSet(String factoryName) {
        return factories().get(factoryName)
                          .get();
    }

    private java.util.Map<String, Supplier<Set<ConfigurationScope>>> factories() {
        return java.util.Map.of(
                "applicationOnly", ConfigurationScopes::applicationOnly,
                "sessionOnly", ConfigurationScopes::sessionOnly,
                "internalGroupsOnly", ConfigurationScopes::internalGroupsOnly,
                "virtualGroupsOnly", ConfigurationScopes::virtualGroupsOnly,
                "internalServersOnly", ConfigurationScopes::internalServersOnly,
                "virtualServersOnly", ConfigurationScopes::virtualServersOnly,
                "groups", ConfigurationScopes::groups,
                "servers", ConfigurationScopes::servers,
                "all", ConfigurationScopes::all,
                "allExcludingVirtualServers", ConfigurationScopes::allExcludingVirtualServers);
    }

    @ParameterizedTest
    @CsvSource(textBlock = """
            groups, INTERNAL_GROUP, VIRTUAL_GROUP
            servers, INTERNAL_SERVER, VIRTUAL_SERVER
            allExcludingVirtualServers, APPLICATION, INTERNAL_GROUP, VIRTUAL_GROUP, INTERNAL_SERVER, SESSION
            """)
    void shouldExposeCompositeScopeSets(String factoryName, ConfigurationScope first, ConfigurationScope second) {
        // When
        Set<ConfigurationScope> scopes = scopeSet(factoryName);

        // Then
        assertThat(scopes).contains(first, second);
    }

    @ParameterizedTest
    @CsvSource(textBlock = """
            all, VIRTUAL_SERVER, true
            allExcludingVirtualServers, VIRTUAL_SERVER, false
            allExcludingVirtualServers, INTERNAL_SERVER, true
            """)
    void shouldRepresentVirtualServerExclusions(String factoryName, ConfigurationScope scope, boolean expectedPresence) {
        // When / Then
        assertThat(scopeSet(factoryName).contains(scope)).isEqualTo(expectedPresence);
    }
}
