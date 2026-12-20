package cz.auderis.audatty.mcp.server;

import com.google.inject.Inject;
import cz.auderis.audatty.mcp.api.McpEndpointContribution;
import cz.auderis.audatty.mcp.api.McpMethodRegistry;
import cz.auderis.audatty.mcp.api.McpResourceDescriptor;
import cz.auderis.audatty.mcp.api.McpToolDescriptor;
import cz.auderis.audatty.mcp.api.McpRequestContext;
import lombok.extern.slf4j.Slf4j;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Provides contribution mcp method registry behavior for MCP server code.
 */

@Slf4j
public final class ContributionMcpMethodRegistry implements McpMethodRegistry {

    private final Map<String, ResourceEntry> resources;
    private final Map<String, ToolEntry> tools;

    /**
     * Coordinates the contribution mcp method registry helper behavior for the surrounding workflow.
     */
    @Inject
    public ContributionMcpMethodRegistry(Set<McpEndpointContribution> contributions) {
        Map<String, ResourceEntry> discoveredResources = new LinkedHashMap<>();
        Map<String, ToolEntry> discoveredTools = new LinkedHashMap<>();
        contributions.forEach(contribution -> register(contribution, discoveredResources, discoveredTools));
        this.resources = Map.copyOf(discoveredResources);
        this.tools = Map.copyOf(discoveredTools);
        log.info("MCP method registry initialized contributionCount={} resourceCount={} toolCount={}",
                contributions.size(),
                resources.size(),
                tools.size());
    }

    private void register(
            McpEndpointContribution contribution,
            Map<String, ResourceEntry> discoveredResources,
            Map<String, ToolEntry> discoveredTools
    ) {
        for (McpResourceDescriptor resource : contribution.resources()) {
            String uri = requireText(resource.uri(), "MCP resource URI");
            if (discoveredResources.putIfAbsent(uri, new ResourceEntry(contribution, resource)) != null) {
                log.error("Duplicate MCP resource URI discovered uri={}", uri);
                throw new IllegalArgumentException("Duplicate MCP resource URI: " + uri);
            }
            log.debug("Registered MCP resource uri={} contribution={}", uri, contribution.getClass()
                                                                                         .getName());
        }
        for (McpToolDescriptor tool : contribution.tools()) {
            String name = requireText(tool.name(), "MCP tool name");
            if (tool.annotations()
                    .readOnlyHint() && tool.annotations()
                                           .destructiveHint()) {
                log.error("Invalid MCP tool annotations name={} readOnly=true destructive=true", name);
                throw new IllegalArgumentException("MCP tool cannot be both read-only and destructive: " + name);
            }
            if (discoveredTools.putIfAbsent(name, new ToolEntry(contribution, tool)) != null) {
                log.error("Duplicate MCP tool name discovered name={}", name);
                throw new IllegalArgumentException("Duplicate MCP tool name: " + name);
            }
            log.debug("Registered MCP tool name={} contribution={}", name, contribution.getClass()
                                                                                       .getName());
        }
    }

    /**
     * Coordinates the require text helper behavior for the surrounding workflow.
     */
    private String requireText(String value, String label) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(label + " must be specified");
        }
        return value;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public List<McpResourceDescriptor> listResources() {
        log.trace("Listing MCP resources count={}", resources.size());
        return resources.values()
                        .stream()
                        .map(ResourceEntry::descriptor)
                        .sorted(Comparator.comparing(McpResourceDescriptor::uri))
                        .toList();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public Object readResource(String uri) {
        if (!McpRequestContext.permitsRead()) {
            throw new IllegalArgumentException("MCP request authority expired or revoked");
        }
        ResourceEntry resource = resources.get(uri);
        if (resource == null) {
            log.warn("MCP resource read rejected reason=UNKNOWN_RESOURCE. Use resources/list.");
            throw new IllegalArgumentException("Unknown MCP resource URI. Use resources/list.");
        }
        log.info("MCP resource read requested uri={}", uri);
        Object result = resource.contribution()
                                .readResource(uri);
        log.info("MCP resource read completed uri={}", uri);
        return result;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public List<McpToolDescriptor> listTools() {
        log.trace("Listing MCP tools count={}", tools.size());
        return tools.values()
                    .stream()
                    .map(ToolEntry::descriptor)
                    .sorted(Comparator.comparing(McpToolDescriptor::name))
                    .toList();
    }

    @Override
    public Object callTool(String name, Map<String, Object> arguments) {
        Map<String, Object> safeArguments = arguments == null ? Map.of() : new LinkedHashMap<>(arguments);
        ToolEntry tool = tools.get(name);
        if (tool == null) {
            log.warn("MCP tool call rejected reason=UNKNOWN_TOOL. Use tools/list.");
            throw new IllegalArgumentException("Unknown MCP tool name. Use tools/list.");
        }
        log.info("MCP tool call requested name={} argumentCount={}", name, safeArguments.size());
        if (!McpRequestContext.permitsRead()
                || !tool.descriptor().annotations().readOnlyHint() && !McpRequestContext.permitsControl()) {
            throw new IllegalArgumentException("MCP operation requires current authenticated authority");
        }
        Object result = tool.contribution()
                            .callTool(name, safeArguments);
        log.info("MCP tool call completed name={}", name);
        return result;
    }

    /**
     * Carries resource entry data across MCP server boundaries.
     */
    private record ResourceEntry(McpEndpointContribution contribution, McpResourceDescriptor descriptor) {
    }

    /**
     * Carries tool entry data across MCP server boundaries.
     */
    private record ToolEntry(McpEndpointContribution contribution, McpToolDescriptor descriptor) {
    }
}
