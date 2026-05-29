package cz.auderis.audatty.mcp.api;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;

/**
 * JSON-schema metadata for one MCP tool argument.
 */
@Retention(RetentionPolicy.RUNTIME)
public @interface McpArgument {

    String name();

    String type() default "string";

    String description() default "";

    boolean required() default true;
}
