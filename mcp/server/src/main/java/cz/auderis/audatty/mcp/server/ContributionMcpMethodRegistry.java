package cz.auderis.audatty.mcp.server;

import com.google.inject.Inject;
import cz.auderis.audatty.mcp.api.McpEndpointContribution;
import cz.auderis.audatty.mcp.api.McpMethodRegistry;
import cz.auderis.audatty.mcp.api.McpResourceDescriptor;
import cz.auderis.audatty.mcp.api.McpToolDescriptor;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class ContributionMcpMethodRegistry implements McpMethodRegistry {

    private final Map<String, ResourceEntry> resources;
    private final Map<String, ToolEntry> tools;

    @Inject
    public ContributionMcpMethodRegistry(Set<McpEndpointContribution> contributions) {
        Map<String, ResourceEntry> discoveredResources = new LinkedHashMap<>();
        Map<String, ToolEntry> discoveredTools = new LinkedHashMap<>();
        contributions.forEach(contribution -> register(contribution, discoveredResources, discoveredTools));
        this.resources = Map.copyOf(discoveredResources);
        this.tools = Map.copyOf(discoveredTools);
    }

    @Override
    public List<McpResourceDescriptor> listResources() {
        return resources.values().stream()
                .map(ResourceEntry::descriptor)
                .sorted(Comparator.comparing(McpResourceDescriptor::uri))
                .toList();
    }

    @Override
    public Object readResource(String uri) {
        ResourceEntry resource = resources.get(uri);
        if (resource == null) {
            throw new IllegalArgumentException("Unknown MCP resource URI: " + uri);
        }
        return resource.contribution().readResource(uri);
    }

    @Override
    public List<McpToolDescriptor> listTools() {
        return tools.values().stream()
                .map(ToolEntry::descriptor)
                .sorted(Comparator.comparing(McpToolDescriptor::name))
                .toList();
    }

    @Override
    public Object callTool(String name) {
        ToolEntry tool = tools.get(name);
        if (tool == null) {
            throw new IllegalArgumentException("Unknown MCP tool name: " + name);
        }
        return tool.contribution().callTool(name);
    }

    private void register(
            McpEndpointContribution contribution,
            Map<String, ResourceEntry> discoveredResources,
            Map<String, ToolEntry> discoveredTools
    ) {
        for (McpResourceDescriptor resource : contribution.resources()) {
            String uri = requireText(resource.uri(), "MCP resource URI");
            if (discoveredResources.putIfAbsent(uri, new ResourceEntry(contribution, resource)) != null) {
                throw new IllegalArgumentException("Duplicate MCP resource URI: " + uri);
            }
        }
        for (McpToolDescriptor tool : contribution.tools()) {
            String name = requireText(tool.name(), "MCP tool name");
            if (tool.annotations().readOnlyHint() && tool.annotations().destructiveHint()) {
                throw new IllegalArgumentException("MCP tool cannot be both read-only and destructive: " + name);
            }
            if (discoveredTools.putIfAbsent(name, new ToolEntry(contribution, tool)) != null) {
                throw new IllegalArgumentException("Duplicate MCP tool name: " + name);
            }
        }
    }

    private String requireText(String value, String label) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(label + " must be specified");
        }
        return value;
    }

    private record ResourceEntry(McpEndpointContribution contribution, McpResourceDescriptor descriptor) {
    }

    private record ToolEntry(McpEndpointContribution contribution, McpToolDescriptor descriptor) {
    }
}
