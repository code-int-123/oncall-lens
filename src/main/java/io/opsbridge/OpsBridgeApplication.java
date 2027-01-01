package io.opsbridge;

import io.opsbridge.config.AppConfig;
import io.opsbridge.config.ConfigLoader;
import io.opsbridge.connector.ConnectorRegistry;
import io.opsbridge.http.JdkHttpTransport;
import io.opsbridge.http.JsonHttp;
import io.opsbridge.kb.EmbeddingProvider;
import io.opsbridge.kb.EmbeddingProviders;
import io.opsbridge.kb.KnowledgeBase;
import io.opsbridge.mcp.McpServers;
import io.opsbridge.mcp.McpToolFactory;
import io.opsbridge.security.SecretRedactor;
import io.opsbridge.tools.OpsFacade;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;

public final class OpsBridgeApplication {
    private static final Logger log = LoggerFactory.getLogger(OpsBridgeApplication.class);

    public static void main(String[] args) throws Exception {
        System.setProperty("org.slf4j.simpleLogger.logFile", "System.err");
        Cli cli = Cli.parse(args);
        if (cli.help) {
            printHelp();
            return;
        }
        SecretRedactor redactor = new SecretRedactor();
        AppConfig config = ConfigLoader.load(cli.config, cli.demo, redactor);
        if (cli.transport != null) {
            config.transport = cli.transport;
        }
        Files.createDirectories(config.dataDir);

        JsonHttp http = new JsonHttp(new JdkHttpTransport(redactor), redactor);
        ConnectorRegistry registry = new ConnectorRegistry(config, http, Clock.systemUTC());
        EmbeddingProvider embeddings = EmbeddingProviders.create(config, http);
        try (KnowledgeBase kb = new KnowledgeBase(config, registry, embeddings)) {
            if (cli.ingest || (config.kb.ingestOnStart && kb.size() == 0)) {
                kb.ingest();
            }
            if (cli.ingest && cli.exitAfterIngest) {
                log.info("Knowledge base ingest complete ({} chunks)", kb.size());
                return;
            }
            OpsFacade facade = new OpsFacade(config, registry, kb);
            McpToolFactory tools = new McpToolFactory(facade, config, redactor);
            log.info("Starting opsbridge-mcp 0.1.0 transport={} demo={} writesEnabled={} embeddings={}",
                    config.transport, config.demo, config.writesEnabled, embeddings.name());
            if ("http".equalsIgnoreCase(config.transport) || "streamable-http".equalsIgnoreCase(config.transport)) {
                McpServers.RunningHttp httpServer = McpServers.startHttp(config, tools);
                log.info("Streamable HTTP listening on http://{}:{}/mcp", config.httpHost, httpServer.port());
                httpServer.jetty().join();
            } else {
                McpServers.startStdio(tools);
                Thread.currentThread().join();
            }
        }
    }

    private static void printHelp() {
        System.err.println("""
                opsbridge-mcp 0.1.0
                Usage: java -jar opsbridge-mcp.jar [options]
                  --demo                 Use invented sample data (no vendor accounts)
                  --transport stdio|http MCP transport (default stdio)
                  --config PATH          YAML config file
                  --ingest               Ingest the knowledge base, then serve
                  --ingest-only          Ingest the knowledge base and exit
                  --help                 Show this help
                """);
    }

    static final class Cli {
        boolean demo;
        boolean help;
        boolean ingest;
        boolean exitAfterIngest;
        String transport;
        Path config;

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
                    default -> throw new IllegalArgumentException("Unknown argument: " + args[i]);
                }
            }
            return cli;
        }
    }
}
