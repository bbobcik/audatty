package cz.auderis.audatty.mcp.server;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class McpHttpRequestPolicyTest {
    @ParameterizedTest
    @CsvSource({"127.0.0.1:37701,true", "localhost:37701,true", "LOCALHOST:37701,true",
            "127.0.0.1:37702,false", "fixture.example:37701,false", "localhost,false", "'',false"})
    void requiresTheLocalEndpointAuthority(String host, boolean accepted) {
        var exchange = new DefaultMcpHttpAuthorizationServiceTest.FakeHttpExchange("127.0.0.1");
        exchange.getRequestHeaders().set("Host", host);
        assertThat(McpHttpRequestPolicy.accepts(exchange)).isEqualTo(accepted);
        exchange.getRequestHeaders().add("Host", host);
        assertThat(McpHttpRequestPolicy.accepts(exchange)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"null", "http://localhost:37701", "https://fixture.example", ""})
    void browserOriginsAreOutsideTheNativeClientPolicy(String origin) {
        var exchange = new DefaultMcpHttpAuthorizationServiceTest.FakeHttpExchange("127.0.0.1");
        exchange.getRequestHeaders().set("Host", "127.0.0.1:37701");
        exchange.getRequestHeaders().set("Origin", origin);
        assertThat(McpHttpRequestPolicy.accepts(exchange)).isFalse();
    }
}
