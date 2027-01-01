package io.oncalllens.e2e;

import io.modelcontextprotocol.client.McpSyncClient;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.testcontainers.containers.Container;
import org.testcontainers.k3s.K3sContainer;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Locale;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("k8s")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class KubernetesE2eTest {
    private K3sContainer k3s;
    private McpSyncClient client;
    private Path config;

    @BeforeAll
    void start() throws Exception {
        k3s = new K3sContainer(DockerImageName.parse("rancher/k3s:v1.30.6-k3s1"));
        // VXLAN flannel needs kernel features that some Docker hosts lack. host-gw keeps
        // the node Ready so the sample deploy, broken rollout, and OOMKill can schedule.
        k3s.withCommand(
                "server",
                "--disable=traefik",
                "--flannel-backend=host-gw",
                "--disable-network-policy",
                "--tls-san=localhost",
                "--tls-san=127.0.0.1");
        k3s.start();
        HttpJson.waitUntil("k3s node Ready", Duration.ofMinutes(2), () -> {
            try {
                String nodes = exec("kubectl", "get", "nodes");
                return nodes.contains(" Ready ") && exec("kubectl", "get", "--raw=/readyz").contains("ok");
            } catch (RuntimeException e) {
                return false;
            }
        });
        k3s.copyFileToContainer(MountableFile.forHostPath(E2ePaths.e2eDir().resolve("k8s/checkout-api.yaml")),
                "/tmp/checkout-api.yaml");
        exec("kubectl", "apply", "-f", "/tmp/checkout-api.yaml");
        exec("kubectl", "create", "serviceaccount", "oncall-lens", "-n", "default");
        exec("kubectl", "create", "clusterrolebinding", "oncall-lens",
                "--clusterrole=cluster-admin", "--serviceaccount=default:oncall-lens");
        HttpJson.waitUntil("checkout-api k8s objects", Duration.ofMinutes(3), () -> {
            try {
                String pods = exec("kubectl", "get", "pods", "-o", "json");
                String events = exec("kubectl", "get", "events", "-o", "json");
                return pods.contains("checkout-api")
                        && (pods.contains("OOMKilled") || events.contains("OOMKilled") || events.contains("OOMKilling"))
                        && (pods.contains("CrashLoopBackOff") || pods.contains("Error") || events.contains("BackOff"))
                        && (pods.contains("ErrImagePull") || pods.contains("ImagePullBackOff") || events.contains("Failed"));
            } catch (RuntimeException e) {
                return false;
            }
        });
        String token = exec("kubectl", "create", "token", "oncall-lens", "-n", "default").trim();
        String server = k3s.getKubeConfigYaml().lines()
                .filter(line -> line.trim().startsWith("server:"))
                .map(line -> line.substring(line.indexOf("https")).replace("\"", "").trim())
                .findFirst()
                .orElseThrow();
        Path data = E2ePaths.workDir().resolve("k8s-data");
        Files.createDirectories(data);
        config = E2eSupport.write(data, "k8s.yaml", E2eSupport.baseYaml(data, """
                kubernetes:
                  server: %s
                  token: %s
                  namespace: default
                  insecureSkipTlsVerify: true
                """.formatted(server, token)));
        client = McpSupport.stdio(config, false);
    }

    @AfterAll
    void stop() {
        McpSupport.close(client);
        if (k3s != null) {
            k3s.stop();
        }
    }

    @Test
    void whatChangedSeesRolloutEventsAndOomKills() {
        String body = McpSupport.call(client, "what_changed", Map.of("service", "checkout-api", "windowMinutes", 180));
        String lower = body.toLowerCase(Locale.ROOT);
        assertTrue(lower.contains("checkout-api"), body);
        assertTrue(lower.contains("deploy") || lower.contains("rollout") || lower.contains("k8s"), body);
        assertTrue(lower.contains("oom") || lower.contains("backoff") || lower.contains("failed")
                || lower.contains("errimage") || lower.contains("crash"), body);
    }

    private String exec(String... command) {
        try {
            Container.ExecResult result = k3s.execInContainer(command);
            if (result.getExitCode() != 0) {
                throw new IllegalStateException(String.join(" ", command)
                        + " exit=" + result.getExitCode()
                        + " stdout=" + result.getStdout()
                        + " stderr=" + result.getStderr());
            }
            return result.getStdout() == null ? "" : result.getStdout();
        } catch (Exception e) {
            throw new IllegalStateException("k3s exec failed: " + e.getMessage(), e);
        }
    }
}
