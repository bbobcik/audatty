package cz.auderis.audatty.mcp.api;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks an operation method as an MCP tool and supplies client-facing metadata.
 *
 * <p>The behavioral hints are part of the public MCP contract and must match
 * whether the tool reads local state, mutates local state, or can affect remote
 * systems through SSH.</p>
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface McpTool {

    String name();

    String description() default "";

    String title() default "";

    boolean readOnlyHint() default false;

    boolean destructiveHint() default true;

    boolean idempotentHint() default false;

    boolean openWorldHint() default true;
}
