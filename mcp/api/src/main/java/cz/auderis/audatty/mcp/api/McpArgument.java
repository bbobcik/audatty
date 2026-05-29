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

    /**
     * Optional JSON property name override.
     * When empty, the record component name is used.
     */
    String name() default "";

    /**
     * JSON schema type advertised to MCP clients.
     */
    String type() default "string";

    /**
     * Human-readable argument description advertised to MCP clients.
     */
    String description() default "";

    /**
     * Whether the argument is listed in the generated schema as required.
     */
    boolean required() default true;
}
