package cz.auderis.audatty.app.logging;

import ch.qos.logback.classic.pattern.ThrowableProxyConverter;
import ch.qos.logback.classic.spi.IThrowableProxy;

/**
 * Provides redacted throwable converter behavior for application logging code.
 */

public final class RedactedThrowableConverter extends ThrowableProxyConverter {

    /**
     * {@inheritDoc}
     */
    @Override
    protected String throwableProxyToString(IThrowableProxy throwableProxy) {
        return LogRedactor.redactThrowable(super.throwableProxyToString(throwableProxy));
    }
}
