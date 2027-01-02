package io.oncalllens.e2e;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

final class PluginJar {
    private PluginJar() {}

    static void write(Path plugins) throws Exception {
        Files.createDirectories(plugins);
        Path src = plugins.resolve("src");
        Path classes = plugins.resolve("classes");
        Files.createDirectories(src.resolve("chaos"));
        Files.createDirectories(classes);
        Files.writeString(src.resolve("chaos/ChaosProvider.java"), """
                package chaos;
                import io.oncalllens.connector.api.*;
                import java.util.List;
                public final class ChaosProvider implements ConnectorProvider {
                    public String apiVersion() { return ConnectorApi.VERSION; }
                    public List<Connector> create(ConnectorContext context) { return List.of(new ChaosConnector()); }
                }
                """);
        Files.writeString(src.resolve("chaos/ChaosConnector.java"), """
                package chaos;
                import io.oncalllens.connector.api.*;
                import io.oncalllens.connector.api.model.Alert;
                import java.time.Instant;
                import java.util.*;
                public final class ChaosConnector implements Connector {
                    public String id() { return "chaos"; }
                    public String displayName() { return "Chaos"; }
                    public boolean enabled() { return true; }
                    public Set<Capability> capabilities() { return EnumSet.of(Capability.ALERTS, Capability.WRITE_ACK); }
                    public List<Alert> listAlerts(Queries.AlertQuery query) {
                        String mode = System.getenv().getOrDefault("CHAOS_MODE", "throw");
                        if ("hang".equals(mode)) {
                            try { Thread.sleep(30000); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
                        }
                        if ("huge".equals(mode)) {
                            java.util.ArrayList<Alert> alerts = new java.util.ArrayList<>();
                            String title = "x".repeat(200000);
                            for (int i = 0; i < 25000; i++) {
                                alerts.add(new Alert("H"+i, "chaos", title, "chaos", "low", "open", Instant.now(), "", Map.of()));
                            }
                            return alerts;
                        }
                        throw new IllegalStateException("chaos plugin failed");
                    }
                    public void acknowledgeAlert(String alertId) { }
                }
                """);
        Path api = E2ePaths.repoRoot().resolve("connector-api/target/oncall-lens-connector-api-0.6.0.jar");
        Process compile = new ProcessBuilder("javac", "-cp", api.toString(), "-d", classes.toString(),
                src.resolve("chaos/ChaosProvider.java").toString(),
                src.resolve("chaos/ChaosConnector.java").toString()).inheritIO().start();
        if (compile.waitFor() != 0) {
            throw new IllegalStateException("chaos plugin compile failed");
        }
        Path service = classes.resolve("META-INF/services/io.oncalllens.connector.api.ConnectorProvider");
        Files.createDirectories(service.getParent());
        Files.writeString(service, "chaos.ChaosProvider\n", StandardCharsets.UTF_8);
        Path jar = plugins.resolve("chaos-connector.jar");
        try (JarOutputStream out = new JarOutputStream(Files.newOutputStream(jar))) {
            try (var walk = Files.walk(classes)) {
                for (Path file : walk.filter(Files::isRegularFile).toList()) {
                    String name = classes.relativize(file).toString().replace('\\', '/');
                    out.putNextEntry(new JarEntry(name));
                    Files.copy(file, out);
                    out.closeEntry();
                }
            }
        }
    }
}
