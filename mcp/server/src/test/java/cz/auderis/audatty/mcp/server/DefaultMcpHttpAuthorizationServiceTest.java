package cz.auderis.audatty.mcp.server;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpContext;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpPrincipal;
import cz.auderis.audatty.settings.McpAuthorizationMode;
import cz.auderis.audatty.settings.McpSettings;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class DefaultMcpHttpAuthorizationServiceTest {

    @Test
    void shouldRequireApprovalAgainAfterReset() {
        // Given
        AtomicInteger approvalCount = new AtomicInteger();
        DefaultMcpHttpAuthorizationService service = new DefaultMcpHttpAuthorizationService(remoteAddress -> {
            approvalCount.incrementAndGet();
            return true;
        });
        McpSettings settings = new McpSettings(
                true,
                "127.0.0.1",
                37701,
                McpAuthorizationMode.APPROVAL_DIALOG,
                "",
                "X-Audatty-MCP-Token");
        HttpExchange exchange = new FakeHttpExchange("127.0.0.1");

        // When
        boolean firstAuthorization = service.isAuthorized(exchange, settings);
        boolean reusedAuthorization = service.isAuthorized(exchange, settings);
        service.resetApprovals();
        boolean renewedAuthorization = service.isAuthorized(exchange, settings);

        // Then
        assertThat(firstAuthorization).isTrue();
        assertThat(reusedAuthorization).isTrue();
        assertThat(renewedAuthorization).isTrue();
        assertThat(approvalCount).hasValue(2);
    }

    private static final class FakeHttpExchange extends HttpExchange {

        private final InetSocketAddress remoteAddress;

        private FakeHttpExchange(String remoteAddress) {
            this.remoteAddress = new InetSocketAddress(remoteAddress, 43121);
        }

        @Override
        public Headers getRequestHeaders() {
            return new Headers();
        }

        @Override
        public Headers getResponseHeaders() {
            return new Headers();
        }

        @Override
        public URI getRequestURI() {
            return URI.create("/mcp");
        }

        @Override
        public String getRequestMethod() {
            return "POST";
        }

        @Override
        public HttpContext getHttpContext() {
            return null;
        }

        @Override
        public void close() {
        }

        @Override
        public InputStream getRequestBody() {
            return InputStream.nullInputStream();
        }

        @Override
        public OutputStream getResponseBody() {
            return OutputStream.nullOutputStream();
        }

        @Override
        public void sendResponseHeaders(int responseCode, long responseLength) {
        }

        @Override
        public InetSocketAddress getRemoteAddress() {
            return remoteAddress;
        }

        @Override
        public int getResponseCode() {
            return 0;
        }

        @Override
        public InetSocketAddress getLocalAddress() {
            return new InetSocketAddress("127.0.0.1", 37701);
        }

        @Override
        public String getProtocol() {
            return "HTTP/1.1";
        }

        @Override
        public Object getAttribute(String name) {
            return null;
        }

        @Override
        public void setAttribute(String name, Object value) {
        }

        @Override
        public void setStreams(InputStream inputStream, OutputStream outputStream) {
        }

        @Override
        public HttpPrincipal getPrincipal() {
            return null;
        }
    }
}
