package io.oncalllens.report;

import java.util.List;
import java.util.Map;

/**
 * Structured incident report. Rendering is separate so new formats can be added as templates.
 */
public record IncidentReport(
        String incidentId,
        String service,
        String title,
        String summary,
        String severity,
        String impact,
        String status,
        String startedAt,
        String detectedAt,
        String resolvedAt,
        String windowStart,
        String windowEnd,
        List<TimelineItem> timeline,
        SuspectedCause suspectedRootCause,
        List<KbMatch> kbMatches,
        List<SimilarIncident> similarPastIncidents,
        List<String> actionsTaken,
        List<String> followUpActions,
        List<String> openQuestions,
        List<String> sources,
        String disclaimer
) {
    public record TimelineItem(String at, String kind, String summary, String source, String ref) {}

    public record EvidenceLink(String kind, String source, String summary, String ref) {}

    public record SuspectedCause(
            String title,
            String confidence,
            String rationale,
            List<EvidenceLink> evidence,
            String disclaimer
    ) {}

    public record KbMatch(String title, String source, String path, String excerpt, String score) {}

    public record SimilarIncident(String incidentId, String title, String service, String whatFixedIt, String score) {}

    public Map<String, Object> asMap() {
        return Map.ofEntries(
                Map.entry("incidentId", incidentId),
                Map.entry("service", service),
                Map.entry("title", title),
                Map.entry("summary", summary),
                Map.entry("severity", severity),
                Map.entry("impact", impact),
                Map.entry("status", status),
                Map.entry("startedAt", startedAt),
                Map.entry("detectedAt", detectedAt),
                Map.entry("resolvedAt", resolvedAt),
                Map.entry("windowStart", windowStart),
                Map.entry("windowEnd", windowEnd),
                Map.entry("timeline", timeline.stream().map(item -> Map.of(
                        "at", item.at(),
                        "kind", item.kind(),
                        "summary", item.summary(),
                        "source", item.source(),
                        "ref", item.ref()
                )).toList()),
                Map.entry("suspectedRootCause", Map.of(
                        "title", suspectedRootCause.title(),
                        "confidence", suspectedRootCause.confidence(),
                        "rationale", suspectedRootCause.rationale(),
                        "disclaimer", suspectedRootCause.disclaimer(),
                        "evidence", suspectedRootCause.evidence().stream().map(link -> Map.of(
                                "kind", link.kind(),
                                "source", link.source(),
                                "summary", link.summary(),
                                "ref", link.ref()
                        )).toList()
                )),
                Map.entry("kbMatches", kbMatches.stream().map(match -> Map.of(
                        "title", match.title(),
                        "source", match.source(),
                        "path", match.path(),
                        "excerpt", match.excerpt(),
                        "score", match.score()
                )).toList()),
                Map.entry("similarPastIncidents", similarPastIncidents == null ? List.of() : similarPastIncidents.stream().map(item -> Map.of(
                        "incidentId", item.incidentId(),
                        "title", item.title(),
                        "service", item.service(),
                        "whatFixedIt", item.whatFixedIt(),
                        "score", item.score()
                )).toList()),
                Map.entry("actionsTaken", actionsTaken),
                Map.entry("followUpActions", followUpActions),
                Map.entry("openQuestions", openQuestions),
                Map.entry("sources", sources),
                Map.entry("disclaimer", disclaimer)
        );
    }
}
