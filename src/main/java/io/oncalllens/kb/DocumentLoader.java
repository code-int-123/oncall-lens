package io.oncalllens.kb;

import io.oncalllens.model.Models.KbDocument;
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
                    walk.filter(Files::isRegularFile).forEach(file -> loadFile(file).ifPresent(docs::add));
                } catch (IOException e) {
                    throw new IllegalStateException("Failed to walk " + path, e);
                }
            } else {
                loadFile(path).ifPresent(docs::add);
            }
        }
        return docs;
    }

    public java.util.Optional<KbDocument> loadFile(Path file) {
        String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
        try {
            if (name.endsWith(".md") || name.endsWith(".txt") || name.endsWith(".markdown")) {
                String text = Files.readString(file, StandardCharsets.UTF_8);
                return java.util.Optional.of(new KbDocument(file.toAbsolutePath().toString(), "local", titleOf(file, text),
                        file.toString(), text));
            }
            if (name.endsWith(".pdf")) {
                try (PDDocument pdf = Loader.loadPDF(file.toFile())) {
                    String text = new PDFTextStripper().getText(pdf);
                    return java.util.Optional.of(new KbDocument(file.toAbsolutePath().toString(), "local-pdf",
                            file.getFileName().toString(), file.toString(), text));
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
}
