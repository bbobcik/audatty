package cz.auderis.audatty.mcp.api;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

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

    McpArgument[] arguments() default {};
}
