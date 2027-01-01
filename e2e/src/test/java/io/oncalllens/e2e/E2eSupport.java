package io.oncalllens.e2e;

import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.spec.McpSchema;

import java.io.IOException;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.TimeUnit;

final class E2eSupport {
    private E2eSupport() {}

    static Path work(String name) throws IOException {
        Path dir = E2ePaths.workDir().resolve(name);
        Files.createDirectories(dir);
        return dir;
    }

    static Path write(Path dir, String file, String yaml) throws IOException {
        Files.createDirectories(dir);
        Path path = dir.resolve(file);
        Files.writeString(path, yaml);
        return path;
    }

    static int freePort() {
        try (ServerSocket socket = new ServerSocket(0)) {
            socket.setReuseAddress(true);
            return socket.getLocalPort();
        } catch (IOException e) {
            throw new IllegalStateException("No free port", e);
        }
    }

    static String demoYaml(Path dataDir, boolean writes) {
        return """
                demo: true
                writesEnabled: %s
                dataDir: %s
                kb:
                  paths:
                    - %s
                  embeddingProvider: hash
                  ingestOnStart: true
                  includeConfluence: false
                plugins:
                  directory: %s
                security:
                  pii:
                    enabled: false
                  audit:
                    enabled: true
                    storage: sqlite
                    sqlitePath: %s
                  approvals:
                    required: false
                    allowSelfApprove: true
                """.formatted(
                writes,
                dataDir.toAbsolutePath(),
                E2ePaths.repoRoot().resolve("demo/kb").toAbsolutePath(),
                dataDir.resolve("no-plugins").toAbsolutePath(),
                dataDir.resolve("audit.sqlite").toAbsolutePath());
    }

    static String baseYaml(Path dataDir, String extra) {
        return """
                demo: false
                writesEnabled: false
                dataDir: %s
                kb:
                  paths:
                    - %s
                  embeddingProvider: hash
                  ingestOnStart: false
                  includeConfluence: false
                plugins:
                  directory: %s
                security:
                  pii:
                    enabled: false
                  audit:
                    enabled: true
                    storage: sqlite
                    sqlitePath: %s
                  approvals:
                    required: false
                    allowSelfApprove: true
                %s
                """.formatted(
                dataDir.toAbsolutePath(),
                E2ePaths.e2eDir().resolve("kb").toAbsolutePath(),
                dataDir.resolve("no-plugins").toAbsolutePath(),
                dataDir.resolve("audit.sqlite").toAbsolutePath(),
                extra == null ? "" : extra);
    }

    static Startup run(Path config, String... extraArgs) throws Exception {
        java.util.List<String> cmd = new java.util.ArrayList<>();
        cmd.add("java");
        McpSupport.addJacoco(cmd);
        cmd.add("-jar");
        cmd.add(E2ePaths.jar().toString());
        cmd.add("--config");
        cmd.add(config.toString());
        if (extraArgs != null) {
            cmd.addAll(java.util.List.of(extraArgs));
        }
        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.redirectErrorStream(true);
        Process process = pb.start();
        boolean finished = process.waitFor(20, TimeUnit.SECONDS);
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        if (!finished) {
            process.destroyForcibly();
        }
        return new Startup(finished ? process.exitValue() : -1, output);
    }

    static boolean failed(McpSchema.CallToolResult result) {
        return result != null && Boolean.TRUE.equals(result.isError());
    }

    static String text(McpSyncClient client, String tool, Map<String, Object> args) {
        return McpSupport.call(client, tool, args);
    }

    static void waitForHttp(Process process, int port) {
        HttpJson.waitUntil("HTTP MCP on " + port, Duration.ofSeconds(60), () -> {
            try {
                HttpJson.get("http://127.0.0.1:" + port + "/mcp");
                return true;
            } catch (RuntimeException e) {
                return process.isAlive() && e.getMessage() != null && e.getMessage().contains("HTTP 4");
            }
        });
    }

    record Startup(int exitCode, String output) {}
}
