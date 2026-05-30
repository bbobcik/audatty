package cz.auderis.audatty.mcp.api;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks an operation method as a bounded MCP resource reader.
 *
 * <p>Resource methods must return DTOs that are already redacted for the URI
 * they expose.</p>
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface McpResource {

    String uri();

    String name();

    String description() default "";

    String mimeType() default "application/json";
}
