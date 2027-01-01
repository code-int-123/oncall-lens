package io.oncalllens.kb;

import io.oncalllens.config.AppConfig;

import java.nio.file.Path;

public final class VectorStores {
    private VectorStores() {}

    public static VectorStore open(AppConfig config) {
        String storage = config.kb.storage == null ? "sqlite" : config.kb.storage.trim().toLowerCase();
        if ("postgres".equals(storage) || "postgresql".equals(storage)) {
            if (!AppConfig.notBlank(config.kb.postgresUrl)) {
                throw new IllegalStateException("kb.storage=postgres requires kb.postgres.url or ONCALL_LENS_POSTGRES_URL");
            }
            return JdbcVectorStore.postgres(config.kb.postgresUrl, config.kb.postgresUser, config.kb.postgresPassword);
        }
        return JdbcVectorStore.sqlite(sqlitePath(config));
    }

    static Path sqlitePath(AppConfig config) {
        Path storePath = Path.of(config.kb.store);
        if (!storePath.isAbsolute()) {
            storePath = config.dataDir.resolve(storePath.getFileName() == null ? "kb.sqlite" : storePath.getFileName().toString());
            if (config.kb.store.contains("/") || config.kb.store.contains("\\")) {
                storePath = Path.of(config.kb.store);
            }
        }
        return storePath;
    }
}
