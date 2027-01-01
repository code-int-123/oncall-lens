package io.oncalllens.kb;

import io.oncalllens.connector.api.model.KbDocument;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

public final class DocumentLoader {
    public List<KbDocument> loadPaths(List<String> paths) {
        List<KbDocument> docs = new ArrayList<>();
        if (paths == null) {
            return docs;
        }
        for (String raw : paths) {
            Path path = Path.of(raw);
            if (!Files.exists(path)) {
                continue;
            }
            if (Files.isDirectory(path)) {
                try (Stream<Path> walk = Files.walk(path)) {
                    walk.filter(Files::isRegularFile).forEach(file -> loadQuietly(file).ifPresent(docs::add));
                } catch (IOException e) {
                    throw new IllegalStateException("Failed to walk " + path, e);
                }
            } else {
                loadQuietly(path).ifPresent(docs::add);
            }
        }
        return docs;
    }

    private java.util.Optional<KbDocument> loadQuietly(Path file) {
        try {
            return loadFile(file);
        } catch (RuntimeException e) {
            return java.util.Optional.of(new KbDocument(file.toAbsolutePath().toString(), "local",
                    file.getFileName().toString(), file.toString(),
                    "Document could not be read: " + file.getFileName(), List.of()));
        }
    }

    public java.util.Optional<KbDocument> loadFile(Path file) {
        String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
        try {
            if (name.endsWith(".md") || name.endsWith(".txt") || name.endsWith(".markdown")) {
                String text = Files.readString(file, StandardCharsets.UTF_8);
                FrontMatter front = FrontMatter.parse(text);
                return java.util.Optional.of(new KbDocument(file.toAbsolutePath().toString(), "local", titleOf(file, front.body()),
                        file.toString(), front.body(), front.allowedTeams()));
            }
            if (name.endsWith(".pdf")) {
                try (PDDocument pdf = Loader.loadPDF(file.toFile())) {
                    String text = new PDFTextStripper().getText(pdf);
                    if (text == null || text.isBlank()) {
                        text = "PDF has no extractable text (empty or scanned): " + file.getFileName();
                    }
                    return java.util.Optional.of(new KbDocument(file.toAbsolutePath().toString(), "local-pdf",
                            file.getFileName().toString(), file.toString(), text, List.of()));
                }
            }
        } catch (IOException e) {
            throw new IllegalStateException("Failed to read " + file, e);
        }
        return java.util.Optional.empty();
    }

    private static String titleOf(Path file, String text) {
        for (String line : text.split("\n")) {
            String trimmed = line.trim();
            if (trimmed.startsWith("# ")) {
                return trimmed.substring(2).trim();
            }
        }
        return file.getFileName().toString();
    }

    record FrontMatter(String body, List<String> allowedTeams) {
        static FrontMatter parse(String text) {
            if (text == null || !text.startsWith("---")) {
                return new FrontMatter(text == null ? "" : text, List.of());
            }
            int end = text.indexOf("\n---", 3);
            if (end < 0) {
                return new FrontMatter(text, List.of());
            }
            String yaml = text.substring(3, end).trim();
            String body = text.substring(end + 4).replaceFirst("^\\s+", "");
            List<String> teams = new ArrayList<>();
            for (String line : yaml.split("\n")) {
                String trimmed = line.trim();
                if (trimmed.startsWith("allowedTeams:") || trimmed.startsWith("allowed_teams:") || trimmed.startsWith("teams:")) {
                    String value = trimmed.substring(trimmed.indexOf(':') + 1).trim();
                    value = value.replace("[", "").replace("]", "");
                    for (String part : value.split(",")) {
                        String team = part.trim().replace("\"", "").replace("'", "");
                        if (!team.isBlank()) {
                            teams.add(team);
                        }
                    }
                }
            }
            return new FrontMatter(body, teams);
        }
    }
}
