package io.oncalllens.mcp;

import io.modelcontextprotocol.json.McpJsonDefaults;
import io.modelcontextprotocol.server.McpServer;
import io.modelcontextprotocol.server.McpSyncServer;
import io.modelcontextprotocol.server.transport.HttpServletStreamableServerTransportProvider;
import io.modelcontextprotocol.server.transport.StdioServerTransportProvider;
import io.modelcontextprotocol.spec.McpSchema;
import io.oncalllens.Version;
import io.oncalllens.config.AppConfig;
import org.eclipse.jetty.ee10.servlet.ServletContextHandler;
import org.eclipse.jetty.ee10.servlet.ServletHolder;
import org.eclipse.jetty.server.Server;
import org.eclipse.jetty.server.ServerConnector;

public final class McpServers {
    private McpServers() {}

    public static McpSyncServer startStdio(McpToolFactory factory) {
        StdioServerTransportProvider transport = new StdioServerTransportProvider(McpJsonDefaults.getMapper());
        return build(McpServer.sync(transport), factory);
    }

    public static RunningHttp startHttp(AppConfig config, McpToolFactory factory) throws Exception {
        HttpServletStreamableServerTransportProvider transport = HttpServletStreamableServerTransportProvider.builder()
                .jsonMapper(McpJsonDefaults.getMapper())
                .mcpEndpoint("/mcp")
                .build();
        McpSyncServer mcp = build(McpServer.sync(transport), factory);

        Server jetty = new Server();
        ServerConnector connector = new ServerConnector(jetty);
        connector.setHost(config.httpHost);
        connector.setPort(config.httpPort);
        jetty.addConnector(connector);

        ServletContextHandler context = new ServletContextHandler("/");
        ServletHolder holder = new ServletHolder(transport);
        holder.setAsyncSupported(true);
        context.addServlet(holder, "/mcp");
        jetty.setHandler(context);
        jetty.start();
        return new RunningHttp(jetty, mcp, connector.getLocalPort());
    }

    private static <S extends McpServer.SyncSpecification<S>> McpSyncServer build(S spec, McpToolFactory factory) {
        return spec.serverInfo("oncall-lens", Version.VALUE)
                .instructions("Self-hosted incident-response MCP. Read-only by default. "
                        + "Use list_active_alerts, correlate_incident, kb_search, and suggest_root_causes. "
                        + "Root-cause output is hypothetical and cites sources. Write tools appear only when enabled.")
                .capabilities(McpSchema.ServerCapabilities.builder().tools(true).build())
                .tools(factory.tools())
                .build();
    }

    public record RunningHttp(Server jetty, McpSyncServer mcp, int port) {
        public void stop() throws Exception {
            mcp.close();
            jetty.stop();
        }
    }
}
