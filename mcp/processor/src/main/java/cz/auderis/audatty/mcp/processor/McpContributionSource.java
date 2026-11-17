package cz.auderis.audatty.mcp.processor;

import cz.auderis.audatty.mcp.api.McpResource;
import cz.auderis.audatty.mcp.api.McpTool;
import javax.lang.model.element.ExecutableElement;
import java.util.List;
import java.util.Map;
import javax.lang.model.util.Types;

import static cz.auderis.audatty.mcp.processor.McpToolInputSchema.quoted;

/** Renders the Java implementation of an annotated endpoint contribution. */
final class McpContributionSource {
    private McpContributionSource() {
    }

    static String render(String packageName, String ownerName, String generatedName, List<ExecutableElement> methods, Types types) {
        StringBuilder source = new StringBuilder();
        source.append(/* language=java */ """
                package %s;

                """.formatted(packageName));
        source.append(/* language=java */ """
                import com.fasterxml.jackson.databind.ObjectMapper;
                import com.google.inject.Inject;
                import cz.auderis.audatty.mcp.api.McpEndpointContribution;
                import cz.auderis.audatty.mcp.api.McpResourceDescriptor;
                import cz.auderis.audatty.mcp.api.McpToolAnnotations;
                import cz.auderis.audatty.mcp.api.McpToolDescriptor;
                import java.util.List;
                import java.util.Map;

                """);
        source.append(/* language=java */ """
                final class %s implements McpEndpointContribution {

                    private final %s target;
                    private final ObjectMapper objectMapper;

                    @Inject
                    %s(%s target, ObjectMapper objectMapper) {
                        this.target = target;
                        this.objectMapper = objectMapper;
                    }

                    %s(%s target) {
                        this(target, new ObjectMapper().findAndRegisterModules());
                    }

                """.formatted(generatedName, ownerName, generatedName, ownerName, generatedName, ownerName));
        appendResources(source, methods);
        appendTools(source, methods, types);
        appendReadResource(source, methods);
        appendCallTool(source, methods);
        appendArgumentReader(source, methods);
        source.append(/* language=java */ """
                }
                """);
        return source.toString();
    }

    /**
     * Appends the append resources data to the current result.
     */
    private static void appendResources(StringBuilder source, List<ExecutableElement> methods) {
        source.append(/* language=java */ """

                /**
                 * {@inheritDoc}
                 */
                @Override
                public List<McpResourceDescriptor> resources() {
                    return List.of(""".indent(4));
        boolean first = true;
        for (ExecutableElement method : methods) {
            McpResource resource = method.getAnnotation(McpResource.class);
            if (resource == null) {
                continue;
            }
            if (!first) {
                source.append(",\n");
            }
            first = false;
            source.append("            new McpResourceDescriptor(")
                  .append(quoted(resource.uri()))
                  .append(", ")
                  .append(quoted(resource.name()))
                  .append(", ")
                  .append(quoted(resource.description()))
                  .append(", ")
                  .append(quoted(resource.mimeType()))
                  .append(")");
        }
        if (!first) {
            source.append('\n');
        }
        source.append(/* language=java */ """
                    );
                }

                """.indent(4));
    }

    /**
     * Appends the append tools data to the current result.
     */
    private static void appendTools(StringBuilder source, List<ExecutableElement> methods, Types types) {
        source.append(/* language=java */ """

                /**
                 * {@inheritDoc}
                 */
                @Override
                public List<McpToolDescriptor> tools() {
                    return List.of(""".indent(4));
        boolean first = true;
        for (ExecutableElement method : methods) {
            McpTool tool = method.getAnnotation(McpTool.class);
            if (tool == null) {
                continue;
            }
            if (!first) {
                source.append(",\n");
            }
            first = false;
            source.append("            new McpToolDescriptor(")
                  .append(quoted(tool.name()))
                  .append(", ")
                  .append(quoted(tool.description()))
                  .append(", ")
                  .append(McpToolInputSchema.expression(method, types))
                  .append(", ")
                  .append("new McpToolAnnotations(")
                  .append(quoted(tool.title()))
                  .append(", ")
                  .append(tool.readOnlyHint())
                  .append(", ")
                  .append(tool.destructiveHint())
                  .append(", ")
                  .append(tool.idempotentHint())
                  .append(", ")
                  .append(tool.openWorldHint())
                  .append("))");
        }
        if (!first) {
            source.append('\n');
        }
        source.append(/* language=java */ """
                    );
                }

                """.indent(4));
    }

    /**
     * Appends the append read resource data to the current result.
     */
    private static void appendReadResource(StringBuilder source, List<ExecutableElement> methods) {
        source.append(/* language=java */ """

                /**
                 * {@inheritDoc}
                 */
                @Override
                public Object readResource(String uri) {
                """.indent(4));
        if (methods.stream()
                   .noneMatch(method -> method.getAnnotation(McpResource.class) != null)) {
            source.append(/* language=java */ """
                        throw new IllegalArgumentException("Unknown MCP resource URI: " + uri);
                    }

                    """.indent(4));
            return;
        }
        source.append(/* language=java */ """
                    return switch (uri) {
                """.indent(4));
        for (ExecutableElement method : methods) {
            McpResource resource = method.getAnnotation(McpResource.class);
            if (resource != null) {
                source.append(/* language=java */ """
                        case %s -> target.%s();
                        """.formatted(quoted(resource.uri()), method.getSimpleName())
                           .indent(12));
            }
        }
        source.append(/* language=java */ """
                        default -> throw new IllegalArgumentException("Unknown MCP resource URI: " + uri);
                    };
                }

                """.indent(4));
    }

    /**
     * Appends the append call tool data to the current result.
     */
    private static void appendCallTool(StringBuilder source, List<ExecutableElement> methods) {
        source.append(/* language=java */ """

                /**
                 * {@inheritDoc}
                 */
                @Override
                public Object callTool(String name, Map<String, Object> arguments) {
                """.indent(4));
        if (methods.stream()
                   .noneMatch(method -> method.getAnnotation(McpTool.class) != null)) {
            source.append(/* language=java */ """
                        throw new IllegalArgumentException("Unknown MCP tool name: " + name);
                    }

                    """.indent(4));
            return;
        }
        source.append(/* language=java */ """
                    return switch (name) {
                """.indent(4));
        for (ExecutableElement method : methods) {
            McpTool tool = method.getAnnotation(McpTool.class);
            if (tool != null) {
                String arguments = "";
                if (method.getParameters()
                          .size() == 1) {
                    arguments = "readArguments(arguments, " + method.getParameters()
                                                                    .getFirst()
                                                                    .asType() + ".class)";
                }
                source.append(/* language=java */ """
                        case %s -> target.%s(%s);
                        """.formatted(quoted(tool.name()), method.getSimpleName(), arguments)
                           .indent(12));
            }
        }
        source.append(/* language=java */ """
                        default -> throw new IllegalArgumentException("Unknown MCP tool name: " + name);
                    };
                }

                """.indent(4));
    }

    /**
     * Appends the append argument reader data to the current result.
     */
    private static void appendArgumentReader(StringBuilder source, List<ExecutableElement> methods) {
        boolean hasArguments = methods.stream()
                                      .anyMatch(method -> method.getParameters()
                                                                .size() == 1);
        if (!hasArguments) {
            return;
        }
        source.append(/* language=java */ """
                private <T> T readArguments(Map<String, Object> arguments, Class<T> type) {
                    Map<String, Object> safeArguments = arguments == null ? Map.of() : arguments;
                    return objectMapper.convertValue(safeArguments, type);
                }

                """.indent(4));
    }
}
