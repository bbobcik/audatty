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
                writer.write(McpContributionSource.render(packageName, ownerName, generatedName, methods,
                        processingEnv.getTypeUtils()));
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
            String name = McpToolInputSchema.argumentName(component, argument);
            RecordComponentElement previous = names.putIfAbsent(name, component);
            if (previous != null) {
                error(component, "Duplicate MCP argument name: " + name);
                return false;
            }
        }
        return true;
    }
}
