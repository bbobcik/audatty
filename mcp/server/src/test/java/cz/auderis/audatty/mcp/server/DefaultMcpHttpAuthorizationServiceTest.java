package cz.auderis.audatty.mcp.server;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpContext;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpPrincipal;
import cz.auderis.audatty.settings.McpAuthorizationMode;
import cz.auderis.audatty.settings.McpSettings;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static cz.auderis.audatty.mcp.api.McpApprovalHandler.Decision.ALLOW_FOR_LISTENER_RUN;
import static cz.auderis.audatty.mcp.api.McpApprovalHandler.Decision.ALLOW_ONCE;
import static cz.auderis.audatty.mcp.api.McpApprovalHandler.Decision.DENY;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Provides default mcp http authorization service test behavior for MCP server code.
 */

class DefaultMcpHttpAuthorizationServiceTest {

    /**
     * Coordinates the should require approval again after reset helper behavior for the surrounding workflow.
     */
    @Test
    void shouldRequireApprovalAgainAfterReset() {
        // Given
        AtomicInteger approvalCount = new AtomicInteger();
        DefaultMcpHttpAuthorizationService service = new DefaultMcpHttpAuthorizationService(remoteAddress -> {
            approvalCount.incrementAndGet();
            return ALLOW_ONCE;
        });
        McpSettings settings = new McpSettings(
                true,
                "127.0.0.1",
                37701,
                McpAuthorizationMode.APPROVAL_DIALOG,
                "X-Audatty-MCP-Token");
        HttpExchange exchange = new FakeHttpExchange("127.0.0.1");

        // When
        var firstAuthorization = service.authorize(exchange, settings, null, true);
        String credential = exchange.getResponseHeaders().getFirst(DefaultMcpHttpAuthorizationService.SESSION_HEADER);
        exchange.getRequestHeaders().set(DefaultMcpHttpAuthorizationService.SESSION_HEADER, credential);
        var reusedAuthorization = service.authorize(exchange, settings, null, false);
        service.resetApprovals();
        var revokedAuthorization = service.authorize(exchange, settings, null, true);
        exchange.getRequestHeaders().clear();
        var renewedAuthorization = service.authorize(exchange, settings, null, true);

        // Then
        assertThat(firstAuthorization).isNotNull();
        assertThat(reusedAuthorization).isSameAs(firstAuthorization);
        assertThat(firstAuthorization.isCurrent()).isFalse();
        assertThat(revokedAuthorization).isNull();
        assertThat(renewedAuthorization).isNotSameAs(firstAuthorization);
        assertThat(approvalCount).hasValue(2);
    }

    private static McpSettings approvalSettings() {
        return new McpSettings(true, "127.0.0.1", 37701, McpAuthorizationMode.APPROVAL_DIALOG, "X-Fixture-Token");
    }

    @Test
    void distinctClientsAtTheSameAddressRequireIndependentApprovalAndContinuation() {
        var approvals = new AtomicInteger();
        var service = new DefaultMcpHttpAuthorizationService(_ -> { approvals.incrementAndGet(); return ALLOW_ONCE; });
        var first = new FakeHttpExchange("127.0.0.1");
        var second = new FakeHttpExchange("127.0.0.1");
        var identityA = service.authorize(first, approvalSettings(), null, true);
        assertThat(service.authorize(second, approvalSettings(), null, false)).isNull();
        var identityB = service.authorize(second, approvalSettings(), null, true);
        assertThat(identityA).isNotSameAs(identityB);
        assertThat(identityA.id()).isNotEqualTo(identityB.id());
        assertThat(approvals).hasValue(2);
        for (var exchange : java.util.List.of(first, second)) {
            exchange.getRequestHeaders().set(DefaultMcpHttpAuthorizationService.SESSION_HEADER,
                    exchange.getResponseHeaders().getFirst(DefaultMcpHttpAuthorizationService.SESSION_HEADER));
        }
        assertThat(service.authorize(first, approvalSettings(), null, false)).isSameAs(identityA);
        assertThat(service.authorize(second, approvalSettings(), null, false)).isSameAs(identityB);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "fixture-unknown", "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA"})
    void invalidContinuationNeverStartsAnotherApproval(String credential) {
        var approvals = new AtomicInteger();
        var service = new DefaultMcpHttpAuthorizationService(_ -> { approvals.incrementAndGet(); return ALLOW_ONCE; });
        var exchange = new FakeHttpExchange("127.0.0.1");
        exchange.getRequestHeaders().set(DefaultMcpHttpAuthorizationService.SESSION_HEADER, credential);
        assertThat(service.authorize(exchange, approvalSettings(), null, true)).isNull();
        assertThat(approvals).hasValue(0);
    }

    @Test
    void resetWhileApprovalIsPendingCannotAuthorizeQueuedWork() throws Exception {
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var prompts = new AtomicInteger();
        var service = new DefaultMcpHttpAuthorizationService(_ -> {
            if (prompts.incrementAndGet() > 1) return DENY;
            entered.countDown();
            try { return release.await(5, TimeUnit.SECONDS) ? ALLOW_FOR_LISTENER_RUN : DENY; }
            catch (InterruptedException exception) { Thread.currentThread().interrupt(); return DENY; }
        });
        try (var executor = Executors.newSingleThreadExecutor()) {
            var pending = executor.submit(() -> service.authorize(new FakeHttpExchange("127.0.0.1"), approvalSettings(), null, true));
            try {
                assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue();
                assertThat(service.authorize(new FakeHttpExchange("127.0.0.1"), approvalSettings(), null, true)).isNull();
                service.resetApprovals();
            } finally {
                release.countDown();
            }
            assertThat(pending.get(5, TimeUnit.SECONDS)).isNull();
            assertThat(service.authorize(new FakeHttpExchange("127.0.0.1"), approvalSettings(), null, true)).isNull();
            assertThat(prompts).hasValue(2);
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void expiresContinuationsAndBoundsRetainedApprovals(boolean allowForRun) {
        var clock = new MutableClock();
        var prompts = new AtomicInteger();
        var service = new DefaultMcpHttpAuthorizationService(_ -> {
            prompts.incrementAndGet();
            return allowForRun ? ALLOW_FOR_LISTENER_RUN : ALLOW_ONCE;
        }, clock);
        var first = new FakeHttpExchange("127.0.0.1");
        var identity = service.authorize(first, approvalSettings(), null, true);
        first.getRequestHeaders().set(DefaultMcpHttpAuthorizationService.SESSION_HEADER,
                first.getResponseHeaders().getFirst(DefaultMcpHttpAuthorizationService.SESSION_HEADER));
        for (int i = 1; i < DefaultMcpHttpAuthorizationService.MAX_APPROVED_CLIENTS; i++) {
            assertThat(service.authorize(new FakeHttpExchange("127.0.0.1"), approvalSettings(), null, true)).isNotNull();
        }
        assertThat(service.authorize(new FakeHttpExchange("127.0.0.1"), approvalSettings(), null, true)).isNull();
        clock.now = clock.now.plus(DefaultMcpHttpAuthorizationService.APPROVAL_LIFETIME);
        assertThat(identity.isCurrent()).isFalse();
        assertThat(service.authorize(first, approvalSettings(), null, false)).isNull();
        assertThat(service.authorize(new FakeHttpExchange("192.0.2.1"), approvalSettings(), null, true)).isNull();
        assertThat(service.authorize(new FakeHttpExchange("127.0.0.1"), approvalSettings(), null, true)).isNotNull();
        assertThat(prompts).hasValue(allowForRun ? 1 : DefaultMcpHttpAuthorizationService.MAX_APPROVED_CLIENTS + 1);
    }

    @Test
    void unauthenticatedModeNeverSuppliesControlAuthority() {
        var service = new DefaultMcpHttpAuthorizationService(_ -> ALLOW_ONCE);
        var identity = service.authorize(new FakeHttpExchange("127.0.0.1"),
                new McpSettings(true, "127.0.0.1", 37701, McpAuthorizationMode.NONE, "X-Fixture"), null, false);
        assertThat(identity.isCurrent()).isTrue();
        assertThat(identity.allowsControl()).isFalse();
        service.resetApprovals();
        assertThat(identity.isCurrent()).isFalse();
    }

    private static final class MutableClock extends Clock {
        Instant now = Instant.parse("2026-11-14T12:00:00Z");
        public ZoneId getZone() { return ZoneOffset.UTC; }
        public Clock withZone(ZoneId zone) { return Clock.fixed(now, zone); }
        public Instant instant() { return now; }
    }

    /**
     * Provides fake http exchange behavior for MCP server code.
     */
    static final class FakeHttpExchange extends HttpExchange {

        private final InetSocketAddress remoteAddress;
        private final Headers requestHeaders = new Headers();
        private final Headers responseHeaders = new Headers();

        FakeHttpExchange(String remoteAddress) {
            this.remoteAddress = new InetSocketAddress(remoteAddress, 43121);
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public Headers getRequestHeaders() {
            return requestHeaders;
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public Headers getResponseHeaders() {
            return responseHeaders;
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public URI getRequestURI() {
            return URI.create("/mcp");
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public String getRequestMethod() {
            return "POST";
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public HttpContext getHttpContext() {
            return null;
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public void close() {
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public InputStream getRequestBody() {
            return InputStream.nullInputStream();
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public OutputStream getResponseBody() {
            return OutputStream.nullOutputStream();
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public void sendResponseHeaders(int responseCode, long responseLength) {
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public InetSocketAddress getRemoteAddress() {
            return remoteAddress;
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public int getResponseCode() {
            return 0;
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public InetSocketAddress getLocalAddress() {
            return new InetSocketAddress("127.0.0.1", 37701);
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public String getProtocol() {
            return "HTTP/1.1";
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public Object getAttribute(String name) {
            return null;
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public void setAttribute(String name, Object value) {
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public void setStreams(InputStream inputStream, OutputStream outputStream) {
        }

        @Override
        public HttpPrincipal getPrincipal() {
            return null;
        }
    }
}
