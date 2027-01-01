package io.oncalllens.e2e;

import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import io.modelcontextprotocol.client.transport.ServerParameters;
import io.modelcontextprotocol.client.transport.StdioClientTransport;
import io.modelcontextprotocol.json.McpJsonDefaults;
import io.modelcontextprotocol.spec.McpSchema;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

final class McpSupport {
    private McpSupport() {}

    static McpSyncClient stdio(Path config, boolean ingest) {
        ServerParameters.Builder builder = ServerParameters.builder("java")
                .args(args(config, ingest, null));
        StdioClientTransport transport = new StdioClientTransport(builder.build(), McpJsonDefaults.getMapper());
        transport.setStdErrorHandler(line -> System.err.println("[oncall-lens] " + line));
        McpSyncClient client = McpClient.sync(transport)
                .requestTimeout(Duration.ofSeconds(60))
                .build();
        client.initialize();
        return client;
    }

    static Process startHttp(Path config, int port) throws Exception {
        ProcessBuilder pb = new ProcessBuilder(
                "java", "-jar", E2ePaths.jar().toString(),
                "--transport", "http",
                "--config", config.toString(),
                "--ingest");
        pb.redirectError(ProcessBuilder.Redirect.INHERIT);
        pb.redirectOutput(ProcessBuilder.Redirect.DISCARD);
        Process process = pb.start();
        HttpJson.waitUntil("HTTP MCP on " + port, Duration.ofSeconds(60), () -> {
            try {
                HttpJson.get("http://127.0.0.1:" + port + "/mcp");
                return true;
            } catch (RuntimeException e) {
                return process.isAlive() && e.getMessage() != null && e.getMessage().contains("HTTP 4");
            }
        });
        return process;
    }

    static McpSyncClient http(int port, String bearer) {
        var builder = HttpClientStreamableHttpTransport.builder("http://127.0.0.1:" + port)
                .endpoint("/mcp");
        if (bearer != null) {
            builder.httpRequestCustomizer((request, method, uri, body, context) ->
                    request.header("Authorization", "Bearer " + bearer));
        }
        McpSyncClient client = McpClient.sync(builder.build())
                .requestTimeout(Duration.ofSeconds(60))
                .build();
        client.initialize();
        return client;
    }

    static String call(McpSyncClient client, String tool, Map<String, Object> args) {
        McpSchema.CallToolResult result = client.callTool(new McpSchema.CallToolRequest(tool, args == null ? Map.of() : args));
        String text = text(result);
        if (Boolean.TRUE.equals(result.isError())) {
            throw new AssertionError(tool + " failed: " + text);
        }
        return text;
    }

    static McpSchema.CallToolResult callRaw(McpSyncClient client, String tool, Map<String, Object> args) {
        return client.callTool(new McpSchema.CallToolRequest(tool, args == null ? Map.of() : args));
    }

    static String text(McpSchema.CallToolResult result) {
        if (result.content() == null) {
            return "";
        }
        return result.content().stream()
                .filter(McpSchema.TextContent.class::isInstance)
                .map(content -> ((McpSchema.TextContent) content).text())
                .collect(Collectors.joining("\n"));
    }

    static List<String> toolNames(McpSyncClient client) {
        return client.listTools().tools().stream().map(McpSchema.Tool::name).toList();
    }

    static void close(McpSyncClient client) {
        if (client != null) {
            client.closeGracefully();
        }
    }

    static void stop(Process process) {
        if (process == null) {
            return;
        }
        process.destroy();
        try {
            if (!process.waitFor(10, TimeUnit.SECONDS)) {
                process.destroyForcibly();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            process.destroyForcibly();
        }
    }

    private static String[] args(Path config, boolean ingest, String transport) {
        if (transport == null && !ingest) {
            return new String[] {"-jar", E2ePaths.jar().toString(), "--config", config.toString()};
        }
        if (transport == null) {
            return new String[] {"-jar", E2ePaths.jar().toString(), "--config", config.toString(), "--ingest"};
        }
        return new String[] {"-jar", E2ePaths.jar().toString(), "--transport", transport, "--config", config.toString(), "--ingest"};
    }
}
