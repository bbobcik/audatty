package cz.auderis.audatty.mcp.processor;

import cz.auderis.audatty.mcp.api.McpArgument;
import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.RecordComponentElement;
import javax.lang.model.element.TypeElement;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import javax.lang.model.util.Types;

/** Emits the Java expression for the declared MCP tool input schema. */
final class McpToolInputSchema {
    private McpToolInputSchema() {
    }

    static String argumentName(RecordComponentElement component, McpArgument argument) {
        return argument.name()
                       .isBlank() ? component.getSimpleName()
                                             .toString() : argument.name();
    }

    /**
     * Coordinates the quoted helper behavior for the surrounding workflow.
     */
    static String quoted(String value) {
        return "\"" + value
                .replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "\\r") + "\"";
    }

    /**
     * Coordinates the input schema helper behavior for the surrounding workflow.
     */
    static String expression(ExecutableElement method, Types types) {
        List<? extends RecordComponentElement> arguments = recordComponents(method, types);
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
    private static List<? extends RecordComponentElement> recordComponents(ExecutableElement method, Types types) {
        if (method.getParameters()
                  .isEmpty()) {
            return List.of();
        }
        Element dtoElement = types.asElement(method.getParameters()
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
    private static String argumentProperties(List<? extends RecordComponentElement> arguments) {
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
    private static String requiredArguments(List<? extends RecordComponentElement> arguments) {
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
    private static String argumentProperty(McpArgument argument) {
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
