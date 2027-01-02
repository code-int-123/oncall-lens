package io.oncalllens;

import io.oncalllens.change.ChangeRegistry;
import io.oncalllens.config.AppConfig;
import io.oncalllens.config.ConfigCheck;
import io.oncalllens.config.ConfigLoader;
import io.oncalllens.connector.ConnectorRegistry;
import io.oncalllens.http.JdkHttpTransport;
import io.oncalllens.http.JsonHttp;
import io.oncalllens.kb.EmbeddingProvider;
import io.oncalllens.kb.EmbeddingProviders;
import io.oncalllens.kb.KnowledgeBase;
import io.oncalllens.metrics.MetricsRegistry;
import io.oncalllens.mcp.McpServers;
import io.oncalllens.mcp.McpToolFactory;
import io.oncalllens.security.SecretRedactor;
import io.oncalllens.security.SecurityRuntime;
import io.oncalllens.tools.OpsFacade;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

public final class OncallLensApplication {
    private static final Logger log = LoggerFactory.getLogger(OncallLensApplication.class);

    public static void main(String[] args) throws Exception {
        System.setProperty("org.slf4j.simpleLogger.logFile", "System.err");
        Cli cli = Cli.parse(args);
        if (cli.help) {
            printHelp();
            return;
        }
        SecretRedactor redactor = new SecretRedactor();
        if (cli.checkConfig) {
            int code = ConfigCheck.run(cli.config, cli.demo, redactor, System.out);
            System.out.flush();
            System.exit(code);
        }
        AppConfig config = ConfigLoader.load(cli.config, cli.demo, redactor);
        if (cli.benchmark) {
            java.nio.file.Path cases = cli.benchmarkCases == null
                    ? java.nio.file.Path.of("benchmark/cases.json") : cli.benchmarkCases;
            Files.createDirectories(config.dataDir);
            System.out.println(io.oncalllens.json.Jsons.pretty(
                    io.oncalllens.benchmark.BenchmarkRunner.run(cases, config.dataDir)));
            return;
        }
        if (cli.transport != null) {
            config.transport = cli.transport;
        }
        Files.createDirectories(config.dataDir);
        boolean httpMode = "http".equalsIgnoreCase(config.transport) || "streamable-http".equalsIgnoreCase(config.transport);
        if (!httpMode && !config.security.approvals.allowSelfApprove) {
            config.security.approvals.allowSelfApprove = true;
        }

        JsonHttp http = new JsonHttp(new JdkHttpTransport(redactor, JdkHttpTransport.configuredSslContext(), false), redactor);
        try (SecurityRuntime security = new SecurityRuntime(config, http, redactor, httpMode)) {
            try {
                security.oauth.refreshAll();
            } catch (RuntimeException e) {
                log.warn("OAuth refresh skipped: {}", redactor.redact(e.getMessage()));
            }
            try (ConnectorRegistry registry = new ConnectorRegistry(config, http, Clock.systemUTC(), security.pii)) {
            EmbeddingProvider embeddings = EmbeddingProviders.create(config, http);
            try (KnowledgeBase kb = new KnowledgeBase(config, registry, embeddings)) {
                if (cli.ingest || (config.kb.ingestOnStart && kb.size() == 0)) {
                    kb.ingest();
                }
                if (cli.ingest && cli.exitAfterIngest) {
                    log.info("Knowledge base ingest complete ({} chunks)", kb.size());
                    return;
                }
                MetricsRegistry metrics = new MetricsRegistry(config, http, Clock.systemUTC());
                ChangeRegistry changes = new ChangeRegistry(config, http, Clock.systemUTC(), redactor);
                OpsFacade facade = new OpsFacade(config, registry, kb, metrics, changes);
                io.oncalllens.topology.TopologyService topology = new io.oncalllens.topology.TopologyService(config, changes, http);
                io.oncalllens.memory.IncidentMemoryService memory = new io.oncalllens.memory.IncidentMemoryService(config, registry, kb);
                io.oncalllens.llm.LlmProvider llm = io.oncalllens.llm.LlmProviders.create(config, http);
                io.oncalllens.webhook.WebhookInbox inbox = new io.oncalllens.webhook.WebhookInbox(config);
                io.oncalllens.investigate.InvestigationService investigations =
                        new io.oncalllens.investigate.InvestigationService(config, facade, llm, topology, memory, inbox, security.audit);
                io.oncalllens.webhook.WebhookRuntime webhooks =
                        new io.oncalllens.webhook.WebhookRuntime(config, inbox, investigations, memory, security.audit);
                facade.attachV050(topology, memory, investigations, webhooks);
                io.oncalllens.console.ReviewStore reviews = new io.oncalllens.console.ReviewStore(config);
                io.oncalllens.postmortem.PostmortemService postmortems =
                        new io.oncalllens.postmortem.PostmortemService(config, facade);
                postmortems.setInbox(inbox);
                io.oncalllens.bot.IncidentBot bot = new io.oncalllens.bot.IncidentBot(
                        config, http, facade, security.approvals, security.audit);
                io.oncalllens.console.ConsoleService console = new io.oncalllens.console.ConsoleService(
                        config, inbox, reviews, facade, postmortems, kb, security.audit, security.approvals);
                facade.attachV060(postmortems, console, bot);
                webhooks.setBot(bot);
                McpToolFactory tools = new McpToolFactory(facade, config, redactor, security);
                ScheduledExecutorService refresher = Executors.newSingleThreadScheduledExecutor(r -> {
                    Thread thread = new Thread(r, "oauth-refresh");
                    thread.setDaemon(true);
                    return thread;
                });
                refresher.scheduleAtFixedRate(() -> {
                    try {
                        security.oauth.refreshAll();
                    } catch (RuntimeException e) {
                        log.warn("OAuth refresh failed: {}", redactor.redact(e.getMessage()));
                    }
                }, 30, 30, TimeUnit.MINUTES);
                registry.plugins().forEach(plugin -> log.info(
                        "Loaded connector plugin {} status={} connectors={}",
                        plugin.jar().isBlank() ? plugin.provider() : plugin.jar(),
                        plugin.status(),
                        plugin.connectors().stream().map(c -> c.id()).toList()));
                log.info("Starting oncall-lens {} transport={} demo={} writesEnabled={} embeddings={}",
                        Version.VALUE,
                        config.transport, config.demo, config.writesEnabled, embeddings.name());
                log.info("Configuration is loaded at startup. Restart oncall-lens to apply config changes.");
                if (httpMode) {
                    McpServers.RunningHttp httpServer = McpServers.startHttp(config, tools, security, webhooks, console, bot);
                    log.info("Streamable HTTP listening on http://{}:{}/mcp", config.httpHost, httpServer.port());
                    if (config.webhooks.enabled) {
                        log.info("Webhook receiver listening on http://{}:{}/webhooks/{{source}}", config.httpHost, httpServer.port());
                    }
                    try {
                        httpServer.await();
                    } finally {
                        reviews.close();
                        webhooks.close();
                        topology.close();
                        memory.close();
                    }
                } else {
                    try {
                        McpServers.startStdio(tools);
                        Thread.currentThread().join();
                    } finally {
                        reviews.close();
                        webhooks.close();
                        topology.close();
                        memory.close();
                    }
                }
            }
            }
        }
    }

    private static void printHelp() {
        System.err.println("""
                oncall-lens 0.6.0
                Usage: java -jar oncall-lens.jar [options]
                  --demo                 Use invented sample data (no vendor accounts)
                  --transport stdio|http MCP transport (default stdio)
                  --config PATH          YAML config file
                  --ingest               Ingest the knowledge base, then serve
                  --ingest-only          Ingest the knowledge base and exit
                  --check-config         Test the configured connectors with read-only requests and exit
                  --benchmark            Run the deterministic RCA benchmark and print JSON
                  --benchmark-cases PATH Benchmark cases file (default benchmark/cases.json)
                  --help                 Show this help
                """);
    }

    static final class Cli {
        boolean demo;
        boolean help;
        boolean ingest;
        boolean exitAfterIngest;
        boolean benchmark;
        boolean checkConfig;
        String transport;
        Path config;
        Path benchmarkCases;

        static Cli parse(String[] args) {
            Cli cli = new Cli();
            for (int i = 0; i < args.length; i++) {
                switch (args[i]) {
                    case "--demo" -> cli.demo = true;
                    case "--help", "-h" -> cli.help = true;
                    case "--ingest" -> cli.ingest = true;
                    case "--ingest-only" -> {
                        cli.ingest = true;
                        cli.exitAfterIngest = true;
                    }
                    case "--transport" -> cli.transport = args[++i];
                    case "--config" -> cli.config = Path.of(args[++i]);
                    case "--check-config" -> cli.checkConfig = true;
                    case "--benchmark" -> cli.benchmark = true;
                    case "--benchmark-cases" -> cli.benchmarkCases = Path.of(args[++i]);
                    default -> throw new IllegalArgumentException("Unknown argument: " + args[i]);
                }
            }
            return cli;
        }
    }
}
