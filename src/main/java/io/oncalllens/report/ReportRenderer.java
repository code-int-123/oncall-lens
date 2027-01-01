package io.oncalllens.report;

import io.oncalllens.config.AppConfig;
import io.oncalllens.json.Jsons;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

public final class ReportRenderer {
    private final AppConfig config;
    private final MustacheRenderer mustache = new MustacheRenderer();

    public ReportRenderer(AppConfig config) {
        this.config = config;
    }

    public RenderedReport render(IncidentReport report, String format) {
        String resolved = format == null || format.isBlank()
                ? (AppConfig.notBlank(config.report.defaultFormat) ? config.report.defaultFormat : "markdown")
                : format.trim();
        if ("json".equalsIgnoreCase(resolved)) {
            return new RenderedReport("json", "application/json", Jsons.pretty(report), report);
        }
        String templateName = "markdown".equalsIgnoreCase(resolved) || "md".equalsIgnoreCase(resolved)
                ? "standard.md"
                : resolved;
        requireSafeTemplateName(templateName);
        String template = loadTemplate(templateName);
        if (template == null) {
            throw new IllegalArgumentException("Unknown report format or template: " + resolved);
        }
        String mediaType = templateName.endsWith(".json") ? "application/json" : "text/markdown";
        return new RenderedReport(resolved, mediaType, keepKeySections(mustache.render(template, report.asMap())), report);
    }

    private String loadTemplate(String name) {
        String fileName = name.endsWith(".md") || name.endsWith(".json") || name.contains(".")
                ? name
                : name + ".md";
        if (AppConfig.notBlank(config.report.templatesDir)) {
            Path path = Path.of(config.report.templatesDir).resolve(fileName);
            if (!Files.exists(path) && !fileName.equals(name)) {
                path = Path.of(config.report.templatesDir).resolve(name);
            }
            if (Files.exists(path)) {
                try {
                    return Files.readString(path);
                } catch (IOException e) {
                    throw new IllegalStateException("Failed to read report template " + path, e);
                }
            }
        }
        String resource = "/reports/" + fileName;
        try (InputStream in = ReportRenderer.class.getResourceAsStream(resource)) {
            if (in == null && !fileName.equals(name)) {
                try (InputStream alt = ReportRenderer.class.getResourceAsStream("/reports/" + name)) {
                    return alt == null ? null : new String(alt.readAllBytes(), StandardCharsets.UTF_8);
                }
            }
            return in == null ? null : new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("Failed to read built-in report template " + resource, e);
        }
    }

    public static String keepKeySections(String body) {
        if (body == null || body.length() <= 20_000) {
            return body;
        }
        String[] markers = {"## Suspected root cause", "## 疑似根因", "## Similar past incidents and what fixed them",
                "## 相似历史事故及修复方式", "## Open questions", "## 待确认问题", "## Sources", "## 来源"};
        StringBuilder kept = new StringBuilder(body.substring(0, Math.min(body.length(), 12_000)));
        kept.append("\n\nReport truncated. Key sections follow.\n");
        for (String marker : markers) {
            int at = body.indexOf(marker);
            if (at >= 0) {
                int end = body.indexOf("\n## ", at + marker.length());
                kept.append('\n').append(end < 0 ? body.substring(at) : body.substring(at, end)).append('\n');
            }
        }
        return kept.toString();
    }

    static void requireSafeTemplateName(String name) {
        if (name == null || name.isBlank() || name.contains("..") || name.contains("/") || name.contains("\\")
                || name.contains(":") || Path.of(name).isAbsolute()) {
            throw new IllegalArgumentException("Report format must be a template file name, not a path: " + name);
        }
    }

    public record RenderedReport(String format, String mediaType, String body, IncidentReport report) {}
}
