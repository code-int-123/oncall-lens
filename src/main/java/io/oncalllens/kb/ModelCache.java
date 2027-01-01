package io.oncalllens.kb;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;

/**
 * Downloads optional local ONNX models into a cache directory on first use.
 */
public final class ModelCache {
    private static final Logger log = LoggerFactory.getLogger(ModelCache.class);

    private final Path cacheDir;
    private final HttpClient client;

    public ModelCache(Path cacheDir) {
        this.cacheDir = cacheDir;
        this.client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(20))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    public Path ensure(String modelId, String fileName, String url) {
        try {
            Path dir = cacheDir.resolve(modelId);
            Files.createDirectories(dir);
            Path dest = dir.resolve(fileName);
            if (Files.exists(dest) && Files.size(dest) > 0) {
                return dest;
            }
            log.info("Downloading {} to {}", url, dest);
            Path tmp = dir.resolve(fileName + ".part");
            HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofMinutes(10))
                    .GET()
                    .build();
            HttpResponse<InputStream> response = client.send(request, HttpResponse.BodyHandlers.ofInputStream());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new IllegalStateException("Failed to download " + url + " HTTP " + response.statusCode());
            }
            try (InputStream in = response.body()) {
                Files.copy(in, tmp, StandardCopyOption.REPLACE_EXISTING);
            }
            Files.move(tmp, dest, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            return dest;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Model download interrupted for " + modelId, e);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to cache model " + modelId + " from " + url, e);
        }
    }
}
