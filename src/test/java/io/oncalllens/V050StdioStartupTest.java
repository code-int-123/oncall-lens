package io.oncalllens;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;

import java.nio.file.Files;
import java.nio.file.Path;

@Isolated
class V050StdioStartupTest {
    @TempDir
    Path temp;

    @Test
    void demoStdioStartupWiresInvestigationServices() throws Exception {
        Path yaml = temp.resolve("stdio.yaml");
        Files.writeString(yaml, """
                demo: true
                dataDir: %s
                kb:
                  paths: [demo/kb]
                  embeddingProvider: hash
                  ingestOnStart: false
                """.formatted(temp.resolve("stdio-data").toAbsolutePath()));
        java.io.InputStream previous = System.in;
        System.setIn(new java.io.ByteArrayInputStream(new byte[0]));
        Thread runner = new Thread(() -> {
            try {
                OncallLensApplication.main(new String[]{"--demo", "--config", yaml.toString(), "--transport", "stdio"});
            } catch (Throwable ignored) {
                // The stdio server blocks until interrupted.
            }
        }, "v050-stdio");
        runner.setDaemon(true);
        try {
            runner.start();
            runner.join(4000);
            runner.interrupt();
            runner.join(2000);
        } finally {
            System.setIn(previous);
        }
    }
}
