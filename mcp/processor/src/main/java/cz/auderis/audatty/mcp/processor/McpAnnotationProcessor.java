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

@SupportedAnnotationTypes({
        "cz.auderis.audatty.mcp.api.McpResource",
        "cz.auderis.audatty.mcp.api.McpTool"
})
@SupportedSourceVersion(SourceVersion.RELEASE_25)
public final class McpAnnotationProcessor extends AbstractProcessor {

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
            if (method.getParameters().size() > 1) {
                error(method, "MCP methods may declare at most one argument DTO");
                continue;
            }
            if (method.getParameters().size() == 1 && isArgumentMap(method)) {
                error(method, "MCP method argument must be a typed DTO, not a raw map");
                continue;
            }
            if (method.getModifiers().contains(Modifier.PRIVATE)) {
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
            methodsByOwner.computeIfAbsent(owner, ignored -> new ArrayList<>()).add(method);
        }
    }

    private void generateContribution(TypeElement owner, List<ExecutableElement> methods) {
        Elements elements = processingEnv.getElementUtils();
        Filer filer = processingEnv.getFiler();
        PackageElement packageElement = elements.getPackageOf(owner);
        String packageName = packageElement.getQualifiedName().toString();
        String ownerName = owner.getSimpleName().toString();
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

    private String source(String packageName, String ownerName, String generatedName, List<ExecutableElement> methods) {
        StringBuilder source = new StringBuilder();
        source.append("package ").append(packageName).append(";\n\n");
        source.append("import com.fasterxml.jackson.databind.ObjectMapper;\n");
        source.append("import com.google.inject.Inject;\n");
        source.append("import cz.auderis.audatty.mcp.api.McpEndpointContribution;\n");
        source.append("import cz.auderis.audatty.mcp.api.McpResourceDescriptor;\n");
        source.append("import cz.auderis.audatty.mcp.api.McpToolAnnotations;\n");
        source.append("import cz.auderis.audatty.mcp.api.McpToolDescriptor;\n");
        source.append("import java.util.List;\n");
        source.append("import java.util.Map;\n\n");
        source.append("final class ").append(generatedName).append(" implements McpEndpointContribution {\n\n");
        source.append("    private final ").append(ownerName).append(" target;\n");
        source.append("    private final ObjectMapper objectMapper;\n\n");
        source.append("    @Inject\n");
        source.append("    ").append(generatedName).append("(").append(ownerName).append(" target, ObjectMapper objectMapper) {\n");
        source.append("        this.target = target;\n");
        source.append("        this.objectMapper = objectMapper;\n");
        source.append("    }\n\n");
        source.append("    ").append(generatedName).append("(").append(ownerName).append(" target) {\n");
        source.append("        this(target, new ObjectMapper().findAndRegisterModules());\n");
        source.append("    }\n\n");
        appendResources(source, methods);
        appendTools(source, methods);
        appendReadResource(source, methods);
        appendCallTool(source, methods);
        appendArgumentReader(source, methods);
        source.append("}\n");
        return source.toString();
    }

    private void appendResources(StringBuilder source, List<ExecutableElement> methods) {
        source.append("    @Override\n");
        source.append("    public List<McpResourceDescriptor> resources() {\n");
        source.append("        return List.of(");
        boolean first = true;
        for (ExecutableElement method : methods) {
            McpResource resource = method.getAnnotation(McpResource.class);
            if (resource == null) {
                continue;
            }
            if (!first) {
                source.append(", ");
            }
            first = false;
            source.append("new McpResourceDescriptor(")
                    .append(quoted(resource.uri())).append(", ")
                    .append(quoted(resource.name())).append(", ")
                    .append(quoted(resource.description())).append(", ")
                    .append(quoted(resource.mimeType())).append(")");
        }
        source.append(");\n");
        source.append("    }\n\n");
    }

    private void appendTools(StringBuilder source, List<ExecutableElement> methods) {
        source.append("    @Override\n");
        source.append("    public List<McpToolDescriptor> tools() {\n");
        source.append("        return List.of(");
        boolean first = true;
        for (ExecutableElement method : methods) {
            McpTool tool = method.getAnnotation(McpTool.class);
            if (tool == null) {
                continue;
            }
            if (!first) {
                source.append(", ");
            }
            first = false;
            source.append("new McpToolDescriptor(")
                    .append(quoted(tool.name())).append(", ")
                    .append(quoted(tool.description())).append(", ")
                    .append(inputSchema(tool)).append(", ")
                    .append("new McpToolAnnotations(")
                    .append(quoted(tool.title())).append(", ")
                    .append(tool.readOnlyHint()).append(", ")
                    .append(tool.destructiveHint()).append(", ")
                    .append(tool.idempotentHint()).append(", ")
                    .append(tool.openWorldHint()).append("))");
        }
        source.append(");\n");
        source.append("    }\n\n");
    }

    private void appendReadResource(StringBuilder source, List<ExecutableElement> methods) {
        source.append("    @Override\n");
        source.append("    public Object readResource(String uri) {\n");
        if (methods.stream().noneMatch(method -> method.getAnnotation(McpResource.class) != null)) {
            source.append("        throw new IllegalArgumentException(\"Unknown MCP resource URI: \" + uri);\n");
            source.append("    }\n\n");
            return;
        }
        source.append("        return switch (uri) {\n");
        for (ExecutableElement method : methods) {
            McpResource resource = method.getAnnotation(McpResource.class);
            if (resource != null) {
                source.append("            case ").append(quoted(resource.uri()))
                        .append(" -> target.").append(method.getSimpleName()).append("();\n");
            }
        }
        source.append("            default -> throw new IllegalArgumentException(\"Unknown MCP resource URI: \" + uri);\n");
        source.append("        };\n");
        source.append("    }\n\n");
    }

    private void appendCallTool(StringBuilder source, List<ExecutableElement> methods) {
        source.append("    @Override\n");
        source.append("    public Object callTool(String name, Map<String, Object> arguments) {\n");
        if (methods.stream().noneMatch(method -> method.getAnnotation(McpTool.class) != null)) {
            source.append("        throw new IllegalArgumentException(\"Unknown MCP tool name: \" + name);\n");
            source.append("    }\n\n");
            return;
        }
        source.append("        return switch (name) {\n");
        for (ExecutableElement method : methods) {
            McpTool tool = method.getAnnotation(McpTool.class);
            if (tool != null) {
                source.append("            case ").append(quoted(tool.name()))
                        .append(" -> target.").append(method.getSimpleName()).append("(");
                if (method.getParameters().size() == 1) {
                    source.append("readArguments(arguments, ")
                            .append(method.getParameters().getFirst().asType())
                            .append(".class)");
                }
                source.append(");\n");
            }
        }
        source.append("            default -> throw new IllegalArgumentException(\"Unknown MCP tool name: \" + name);\n");
        source.append("        };\n");
        source.append("    }\n\n");
    }

    private void appendArgumentReader(StringBuilder source, List<ExecutableElement> methods) {
        boolean hasArguments = methods.stream().anyMatch(method -> method.getParameters().size() == 1);
        if (!hasArguments) {
            return;
        }
        source.append("    private <T> T readArguments(Map<String, Object> arguments, Class<T> type) {\n");
        source.append("        Map<String, Object> safeArguments = arguments == null ? Map.of() : arguments;\n");
        source.append("        return objectMapper.convertValue(safeArguments, type);\n");
        source.append("    }\n\n");
    }

    private boolean isArgumentMap(ExecutableElement method) {
        String typeName = method.getParameters().get(0).asType().toString();
        return typeName.equals("java.util.Map<java.lang.String,java.lang.Object>")
                || typeName.equals("java.util.Map<java.lang.String, java.lang.Object>")
                || typeName.equals("java.util.Map");
    }

    private String inputSchema(McpTool tool) {
        McpArgument[] arguments = tool.arguments();
        StringBuilder schema = new StringBuilder();
        schema.append("Map.of(\"type\", \"object\", \"properties\", ");
        schema.append(argumentProperties(arguments));
        if (requiredArguments(arguments).isEmpty()) {
            schema.append(", \"additionalProperties\", false)");
        } else {
            schema.append(", \"required\", ").append(requiredArguments(arguments));
            schema.append(", \"additionalProperties\", false)");
        }
        return schema.toString();
    }

    private String argumentProperties(McpArgument[] arguments) {
        if (arguments.length == 0) {
            return "Map.of()";
        }
        StringBuilder properties = new StringBuilder("Map.ofEntries(");
        for (int index = 0; index < arguments.length; index++) {
            if (index > 0) {
                properties.append(", ");
            }
            McpArgument argument = arguments[index];
            properties.append("Map.entry(")
                    .append(quoted(argument.name()))
                    .append(", ")
                    .append(argumentProperty(argument))
                    .append(")");
        }
        properties.append(")");
        return properties.toString();
    }

    private String argumentProperty(McpArgument argument) {
        StringBuilder property = new StringBuilder();
        property.append("Map.of(\"type\", ").append(quoted(argument.type()));
        if (!argument.description().isBlank()) {
            property.append(", \"description\", ").append(quoted(argument.description()));
        }
        property.append(")");
        return property.toString();
    }

    private String requiredArguments(McpArgument[] arguments) {
        List<String> required = new ArrayList<>();
        for (McpArgument argument : arguments) {
            if (argument.required()) {
                required.add(argument.name());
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

    private String quoted(String value) {
        return "\"" + value
                .replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "\\r") + "\"";
    }

    private void error(Element element, String message) {
        processingEnv.getMessager().printMessage(Diagnostic.Kind.ERROR, message, element);
    }
}
