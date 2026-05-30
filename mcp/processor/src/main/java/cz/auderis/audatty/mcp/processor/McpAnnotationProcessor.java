package cz.auderis.audatty.mcp.processor;

import cz.auderis.audatty.mcp.api.McpResource;
import cz.auderis.audatty.mcp.api.McpTool;
import cz.auderis.audatty.mcp.api.McpArgument;

import javax.annotation.processing.AbstractProcessor;
import javax.annotation.processing.Filer;
import javax.annotation.processing.RoundEnvironment;
import javax.annotation.processing.SupportedAnnotationTypes;
import javax.annotation.processing.SupportedSourceVersion;
import javax.lang.model.SourceVersion;
import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.Modifier;
import javax.lang.model.element.PackageElement;
import javax.lang.model.element.RecordComponentElement;
import javax.lang.model.element.TypeElement;
import javax.lang.model.util.Elements;
import javax.tools.Diagnostic;
import javax.tools.JavaFileObject;
import java.io.IOException;
import java.io.Writer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Provides mcp annotation processor behavior for MCP annotation processing code.
 */
@SupportedAnnotationTypes({
        "cz.auderis.audatty.mcp.api.McpResource",
        "cz.auderis.audatty.mcp.api.McpTool"
})
@SupportedSourceVersion(SourceVersion.RELEASE_25)
public final class McpAnnotationProcessor extends AbstractProcessor {

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean process(Set<? extends TypeElement> annotations, RoundEnvironment roundEnv) {
        Map<TypeElement, List<ExecutableElement>> methodsByOwner = new LinkedHashMap<>();
        collect(roundEnv.getElementsAnnotatedWith(McpResource.class), methodsByOwner);
        collect(roundEnv.getElementsAnnotatedWith(McpTool.class), methodsByOwner);
        methodsByOwner.forEach(this::generateContribution);
        return false;
    }

    private void collect(Set<? extends Element> elements, Map<TypeElement, List<ExecutableElement>> methodsByOwner) {
        for (Element element : elements) {
            if (element.getKind() != ElementKind.METHOD) {
                error(element, "MCP annotations can be used only on methods");
                continue;
            }
            ExecutableElement method = (ExecutableElement) element;
            if (method.getParameters()
                      .size() > 1) {
                error(method, "MCP methods may declare at most one argument DTO");
                continue;
            }
            if (method.getParameters()
                      .size() == 1 && isArgumentMap(method)) {
                error(method, "MCP method argument must be a typed DTO, not a raw map");
                continue;
            }
            if (method.getParameters()
                      .size() == 1 && !validateArgumentDto(method)) {
                continue;
            }
            if (method.getModifiers()
                      .contains(Modifier.PRIVATE)) {
                error(method, "MCP annotated methods must not be private");
                continue;
            }
            if (method.getAnnotation(McpResource.class) != null && method.getAnnotation(McpTool.class) != null) {
                error(method, "MCP method cannot be both resource and tool");
                continue;
            }
            McpTool tool = method.getAnnotation(McpTool.class);
            if (tool != null && tool.readOnlyHint() && tool.destructiveHint()) {
                error(method, "MCP tool cannot be both read-only and destructive");
                continue;
            }
            TypeElement owner = (TypeElement) method.getEnclosingElement();
            methodsByOwner.computeIfAbsent(owner, ignored -> new ArrayList<>())
                          .add(method);
        }
    }

    /**
     * Coordinates the generate contribution helper behavior for the surrounding workflow.
     */
    private void generateContribution(TypeElement owner, List<ExecutableElement> methods) {
        Elements elements = processingEnv.getElementUtils();
        Filer filer = processingEnv.getFiler();
        PackageElement packageElement = elements.getPackageOf(owner);
        String packageName = packageElement.getQualifiedName()
                                           .toString();
        String ownerName = owner.getSimpleName()
                                .toString();
        String generatedName = ownerName + "_McpContribution";
        String qualifiedName = packageName + "." + generatedName;
        try {
            JavaFileObject sourceFile = filer.createSourceFile(qualifiedName, owner);
            try (Writer writer = sourceFile.openWriter()) {
                writer.write(source(packageName, ownerName, generatedName, methods));
            }
        } catch (IOException exception) {
            error(owner, "Cannot generate MCP contribution: " + exception.getMessage());
        }
    }

    private void error(Element element, String message) {
        processingEnv.getMessager()
                     .printMessage(Diagnostic.Kind.ERROR, message, element);
    }

    /**
     * Returns whether is argument map is true for the current state.
     */
    private boolean isArgumentMap(ExecutableElement method) {
        String typeName = method.getParameters()
                                .get(0)
                                .asType()
                                .toString();
        return typeName.equals("java.util.Map<java.lang.String,java.lang.Object>")
                || typeName.equals("java.util.Map<java.lang.String, java.lang.Object>")
                || typeName.equals("java.util.Map");
    }

    /**
     * Validates the validate argument dto input before it is used.
     */
    private boolean validateArgumentDto(ExecutableElement method) {
        Element dtoElement = processingEnv.getTypeUtils()
                                          .asElement(method.getParameters()
                                                           .get(0)
                                                           .asType());
        if (!(dtoElement instanceof TypeElement dtoType) || dtoType.getKind() != ElementKind.RECORD) {
            error(method, "MCP method argument must be a record DTO");
            return false;
        }
        Map<String, RecordComponentElement> names = new LinkedHashMap<>();
        for (RecordComponentElement component : dtoType.getRecordComponents()) {
            McpArgument argument = component.getAnnotation(McpArgument.class);
            if (argument == null) {
                error(component, "MCP record component must declare @McpArgument metadata");
                return false;
            }
            String name = argumentName(component, argument);
            RecordComponentElement previous = names.putIfAbsent(name, component);
            if (previous != null) {
                error(component, "Duplicate MCP argument name: " + name);
                return false;
            }
        }
        return true;
    }

    /**
     * Coordinates the source helper behavior for the surrounding workflow.
     */
    private String source(String packageName, String ownerName, String generatedName, List<ExecutableElement> methods) {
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
        appendTools(source, methods);
        appendReadResource(source, methods);
        appendCallTool(source, methods);
        appendArgumentReader(source, methods);
        source.append(/* language=java */ """
                }
                """);
        return source.toString();
    }

    private String argumentName(RecordComponentElement component, McpArgument argument) {
        return argument.name()
                       .isBlank() ? component.getSimpleName()
                                             .toString() : argument.name();
    }

    /**
     * Appends the append resources data to the current result.
     */
    private void appendResources(StringBuilder source, List<ExecutableElement> methods) {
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
    private void appendTools(StringBuilder source, List<ExecutableElement> methods) {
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
                  .append(inputSchema(method))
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
    private void appendReadResource(StringBuilder source, List<ExecutableElement> methods) {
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
    private void appendCallTool(StringBuilder source, List<ExecutableElement> methods) {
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
    private void appendArgumentReader(StringBuilder source, List<ExecutableElement> methods) {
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

    /**
     * Coordinates the quoted helper behavior for the surrounding workflow.
     */
    private String quoted(String value) {
        return "\"" + value
                .replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "\\r") + "\"";
    }

    /**
     * Coordinates the input schema helper behavior for the surrounding workflow.
     */
    private String inputSchema(ExecutableElement method) {
        List<? extends RecordComponentElement> arguments = recordComponents(method);
        StringBuilder schema = new StringBuilder();
        schema.append("Map.of(\"type\", \"object\", \"properties\", ");
        schema.append(argumentProperties(arguments));
        if (requiredArguments(arguments).isEmpty()) {
            schema.append(", \"additionalProperties\", false)");
        } else {
            schema.append(", \"required\", ")
                  .append(requiredArguments(arguments));
            schema.append(", \"additionalProperties\", false)");
        }
        return schema.toString();
    }

    /**
     * Records the record components observation for diagnostics and semantic state.
     */
    private List<? extends RecordComponentElement> recordComponents(ExecutableElement method) {
        if (method.getParameters()
                  .isEmpty()) {
            return List.of();
        }
        Element dtoElement = processingEnv.getTypeUtils()
                                          .asElement(method.getParameters()
                                                           .get(0)
                                                           .asType());
        if (dtoElement instanceof TypeElement dtoType && dtoType.getKind() == ElementKind.RECORD) {
            return dtoType.getRecordComponents();
        }
        return List.of();
    }

    /**
     * Coordinates the argument properties helper behavior for the surrounding workflow.
     */
    private String argumentProperties(List<? extends RecordComponentElement> arguments) {
        if (arguments.isEmpty()) {
            return "Map.of()";
        }
        StringBuilder properties = new StringBuilder("Map.ofEntries(");
        for (int index = 0; index < arguments.size(); index++) {
            if (index > 0) {
                properties.append(", ");
            }
            RecordComponentElement component = arguments.get(index);
            McpArgument argument = component.getAnnotation(McpArgument.class);
            properties.append("Map.entry(")
                      .append(quoted(argumentName(component, argument)))
                      .append(", ")
                      .append(argumentProperty(argument))
                      .append(")");
        }
        properties.append(")");
        return properties.toString();
    }

    /**
     * Coordinates the required arguments helper behavior for the surrounding workflow.
     */
    private String requiredArguments(List<? extends RecordComponentElement> arguments) {
        List<String> required = new ArrayList<>();
        for (RecordComponentElement component : arguments) {
            McpArgument argument = component.getAnnotation(McpArgument.class);
            if (argument.required()) {
                required.add(argumentName(component, argument));
            }
        }
        if (required.isEmpty()) {
            return "";
        }
        StringBuilder result = new StringBuilder("List.of(");
        for (int index = 0; index < required.size(); index++) {
            if (index > 0) {
                result.append(", ");
            }
            result.append(quoted(required.get(index)));
        }
        result.append(")");
        return result.toString();
    }

    /**
     * Coordinates the argument property helper behavior for the surrounding workflow.
     */
    private String argumentProperty(McpArgument argument) {
        StringBuilder property = new StringBuilder();
        property.append("Map.of(\"type\", ")
                .append(quoted(argument.type()));
        if (!argument.description()
                     .isBlank()) {
            property.append(", \"description\", ")
                    .append(quoted(argument.description()));
        }
        property.append(")");
        return property.toString();
    }
}
