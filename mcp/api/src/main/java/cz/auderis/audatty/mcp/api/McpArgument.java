package cz.auderis.audatty.mcp.api;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * JSON-schema metadata for one MCP tool argument record component.
 */
@Target(ElementType.RECORD_COMPONENT)
@Retention(RetentionPolicy.RUNTIME)
public @interface McpArgument {

    String name() default "";

    String type() default "string";

    String description() default "";

    boolean required() default true;
}
