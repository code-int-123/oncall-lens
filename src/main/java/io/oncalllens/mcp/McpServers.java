package io.oncalllens.mcp;

import io.modelcontextprotocol.common.McpTransportContext;
import io.modelcontextprotocol.json.McpJsonDefaults;
import io.modelcontextprotocol.server.McpServer;
import io.modelcontextprotocol.server.McpSyncServer;
import io.modelcontextprotocol.server.transport.HttpServletStreamableServerTransportProvider;
import io.modelcontextprotocol.server.transport.StdioServerTransportProvider;
import io.modelcontextprotocol.spec.McpSchema;
import io.oncalllens.Version;
import io.oncalllens.config.AppConfig;
import io.oncalllens.security.Principal;
import io.oncalllens.security.SecurityRuntime;
import jakarta.servlet.DispatcherType;
import org.eclipse.jetty.ee10.servlet.FilterHolder;
import org.eclipse.jetty.ee10.servlet.ServletContextHandler;
import org.eclipse.jetty.ee10.servlet.ServletHolder;
import org.eclipse.jetty.server.Server;
import org.eclipse.jetty.server.ServerConnector;

import java.util.EnumSet;
import java.util.Map;

public final class McpServers {
    private McpServers() {}

    public static McpSyncServer startStdio(McpToolFactory factory) {
        StdioServerTransportProvider transport = new StdioServerTransportProvider(
                McpJsonDefaults.getMapper(), new JsonLineInputStream(System.in), System.out);
        return build(McpServer.sync(transport), factory);
    }

    public static RunningHttp startHttp(AppConfig config, McpToolFactory factory) throws Exception {
        return startHttp(config, factory, null);
    }

    public static RunningHttp startHttp(AppConfig config, McpToolFactory factory, SecurityRuntime security) throws Exception {
        return startHttp(config, factory, security, null);
    }

    public static RunningHttp startHttp(AppConfig config, McpToolFactory factory, SecurityRuntime security,
                                        io.oncalllens.webhook.WebhookRuntime webhooks) throws Exception {
        return startHttp(config, factory, security, webhooks, null, null);
    }

    public static RunningHttp startHttp(AppConfig config, McpToolFactory factory, SecurityRuntime security,
                                        io.oncalllens.webhook.WebhookRuntime webhooks,
                                        io.oncalllens.console.ConsoleService console,
                                        io.oncalllens.bot.IncidentBot bot) throws Exception {
        HttpServletStreamableServerTransportProvider transport = HttpServletStreamableServerTransportProvider.builder()
                .jsonMapper(McpJsonDefaults.getMapper())
                .mcpEndpoint("/mcp")
                .contextExtractor(request -> {
                    Object attr = request.getAttribute("oncall.principal");
                    Principal principal = attr instanceof Principal p ? p
                            : (security == null ? Principal.anonymousHttp() : security.authenticate(request.getHeader("Authorization")));
                    return McpTransportContext.create(Map.of("principal", principal));
                })
                .build();
        McpSyncServer mcp = build(McpServer.sync(transport), factory);

        Server jetty = new Server();
        ServerConnector connector = new ServerConnector(jetty);
        connector.setHost(config.httpHost);
        connector.setPort(config.httpPort);
        jetty.addConnector(connector);
        jetty.setStopTimeout(15_000);

        ServletContextHandler context = new ServletContextHandler("/");
        if (security != null) {
            FilterHolder filter = new FilterHolder(new OidcFilter(security));
            context.addFilter(filter, "/mcp", EnumSet.of(DispatcherType.REQUEST, DispatcherType.ASYNC));
            context.addFilter(filter, "/mcp/*", EnumSet.of(DispatcherType.REQUEST, DispatcherType.ASYNC));
            context.addFilter(filter, "/approvals", EnumSet.of(DispatcherType.REQUEST, DispatcherType.ASYNC));
            context.addFilter(filter, "/approvals/*", EnumSet.of(DispatcherType.REQUEST, DispatcherType.ASYNC));
            context.addFilter(filter, "/console", EnumSet.of(DispatcherType.REQUEST, DispatcherType.ASYNC));
            context.addFilter(filter, "/console/*", EnumSet.of(DispatcherType.REQUEST, DispatcherType.ASYNC));
            context.addFilter(filter, "/bot", EnumSet.of(DispatcherType.REQUEST, DispatcherType.ASYNC));
            context.addFilter(filter, "/bot/*", EnumSet.of(DispatcherType.REQUEST, DispatcherType.ASYNC));
            context.addServlet(new ServletHolder(new ApprovalServlet(security)), "/approvals/*");
        }
        if (console != null && config.console.enabled) {
            context.addServlet(new ServletHolder(new io.oncalllens.console.ConsoleServlet(console)), "/console");
            context.addServlet(new ServletHolder(new io.oncalllens.console.ConsoleServlet(console)), "/console/*");
        }
        if (bot != null && config.bot.enabled) {
            context.addServlet(new ServletHolder(new io.oncalllens.bot.BotServlet(bot)), "/bot/*");
        }
        if (webhooks != null && config.webhooks.enabled) {
            context.addServlet(new ServletHolder(new io.oncalllens.webhook.WebhookServlet(webhooks)), "/webhooks/*");
        }
        ServletHolder holder = new ServletHolder(transport);
        holder.setAsyncSupported(true);
        context.addServlet(holder, "/mcp");
        context.addServlet(holder, "/mcp/*");
        jetty.setHandler(context);
        jetty.start();
        return new RunningHttp(jetty, mcp, connector.getLocalPort());
    }

    private static <S extends McpServer.SyncSpecification<S>> McpSyncServer build(S spec, McpToolFactory factory) {
        return spec.serverInfo("oncall-lens", Version.VALUE)
                .instructions("Self-hosted incident-response MCP. Read-only by default. "
                        + "Use list_active_alerts, correlate_incident, what_changed, kb_search, and suggest_root_causes. "
                        + "Root-cause output is hypothetical and cites sources. Write tools appear only when enabled.")
                .capabilities(McpSchema.ServerCapabilities.builder().tools(true).build())
                .tools(factory.tools())
                .build();
    }

    public record RunningHttp(Server jetty, McpSyncServer mcp, int port) {
        public void await() throws Exception {
            Thread shutdown = new Thread(() -> {
                try {
                    stop();
                } catch (Exception ignored) {
                    // The process is exiting; the join below returns when Jetty stops.
                }
            }, "oncall-lens-shutdown");
            Runtime.getRuntime().addShutdownHook(shutdown);
            jetty.join();
        }

        public void stop() throws Exception {
            mcp.close();
            jetty.stop();
        }
    }
}
