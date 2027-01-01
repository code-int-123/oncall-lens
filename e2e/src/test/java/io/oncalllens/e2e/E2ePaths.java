package io.oncalllens.e2e;

import java.nio.file.Files;
import java.nio.file.Path;

final class E2ePaths {
    private E2ePaths() {}

    static Path repoRoot() {
        Path cwd = Path.of("").toAbsolutePath().normalize();
        if (Files.isRegularFile(cwd.resolve("e2e/pom.xml"))) {
            return cwd;
        }
        if (cwd.getFileName() != null && "e2e".equals(cwd.getFileName().toString())
                && Files.isRegularFile(cwd.resolve("pom.xml"))) {
            return cwd.getParent();
        }
        Path cursor = cwd;
        while (cursor != null) {
            if (Files.isRegularFile(cursor.resolve("e2e/pom.xml"))
                    && Files.isRegularFile(cursor.resolve("pom.xml"))) {
                return cursor;
            }
            cursor = cursor.getParent();
        }
        throw new IllegalStateException("Cannot locate oncall-lens repository root from " + cwd);
    }

    static Path e2eDir() {
        return repoRoot().resolve("e2e");
    }

    static Path jar() {
        Path jar = repoRoot().resolve("target/oncall-lens.jar");
        if (!Files.isRegularFile(jar)) {
            throw new IllegalStateException("Build the main jar first: mvn -DskipTests package (" + jar + ")");
        }
        return jar;
    }

    static Path workDir() {
        return e2eDir().resolve("target/e2e-work");
    }
}
