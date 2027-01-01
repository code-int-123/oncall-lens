package io.oncalllens.analysis;

import io.oncalllens.kb.KnowledgeBase;
import io.oncalllens.model.Models.Alert;
import io.oncalllens.model.Models.ChangeEvent;
import io.oncalllens.model.Models.CorrelationReport;
import io.oncalllens.model.Models.ErrorIssue;
import io.oncalllens.model.Models.Evidence;
import io.oncalllens.model.Models.Hypothesis;
import io.oncalllens.model.Models.KbHit;
import io.oncalllens.model.Models.LogLine;
import io.oncalllens.model.Models.RootCauseReport;
import io.oncalllens.model.Models.TraceEvent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Ranks hypotheses from correlated signals and knowledge-base hits.
 * Confidence is capped below 1.0; this never claims certainty.
 */
public final class RootCauseAnalyzer {
    public static final String DISCLAIMER =
            "These are ranked hypotheses, not confirmed root causes. Confidence is an estimate from overlapping signals "
                    + "and cited sources. Verify each item with the recommended checks before acting.";

    private final KnowledgeBase knowledgeBase;

    public RootCauseAnalyzer(KnowledgeBase knowledgeBase) {
        this.knowledgeBase = knowledgeBase;
    }

    public RootCauseReport suggest(CorrelationReport correlation, String extraContext) {
        String query = buildQuery(correlation, extraContext);
        List<KbHit> hits = knowledgeBase.search(query, 6);
        List<Hypothesis> hypotheses = new ArrayList<>();

        hypotheses.add(changeHypothesis(correlation, hits));
        hypotheses.add(errorPatternHypothesis(correlation, hits));
        hypotheses.add(dependencyHypothesis(correlation, hits));
        if (!hits.isEmpty()) {
            hypotheses.add(kbHypothesis(correlation, hits));
        }

        hypotheses.removeIf(h -> h.confidence() < 0.18);
        hypotheses.sort(Comparator.comparingDouble(Hypothesis::confidence).reversed());
        List<Hypothesis> ranked = new ArrayList<>();
        int rank = 1;
        for (Hypothesis h : hypotheses) {
            ranked.add(new Hypothesis(rank++, h.title(), cap(h.confidence()), h.rationale(), h.evidence(), h.citations(), h.nextChecks()));
        }
        if (ranked.isEmpty()) {
            ranked.add(new Hypothesis(1, "Insufficient overlapping signals", 0.2,
                    "The available alerts, errors and knowledge-base hits do not yet support a stronger hypothesis.",
                    List.of(), hits, List.of("Widen the time window", "Confirm the service name", "Ingest more runbooks")));
        }
        return new RootCauseReport(DISCLAIMER, correlation.service(), correlation.windowStart(), correlation.windowEnd(),
                ranked, hits);
    }

    private Hypothesis changeHypothesis(CorrelationReport c, List<KbHit> hits) {
        List<Evidence> evidence = new ArrayList<>();
        double confidence = 0.22;
        String title = "Recent deploy or config change";
        String rationale = "No change events were found in the window.";
        if (!c.changes().isEmpty()) {
            ChangeEvent change = c.changes().getFirst();
            evidence.add(new Evidence("change", change.provider(), change.summary(), change.id()));
            confidence += 0.28;
            rationale = "A change landed shortly before the incident window: " + change.summary();
            title = "Regression introduced by " + change.kind() + " " + change.id();
            if (!c.alerts().isEmpty()) {
                Alert alert = c.alerts().getFirst();
                evidence.add(new Evidence("alert", alert.provider(), alert.title(), alert.id()));
                confidence += 0.08;
            }
        }
        if (c.traces() != null) {
            for (TraceEvent trace : c.traces()) {
                if (trace.error()) {
                    evidence.add(new Evidence("trace", trace.provider(), trace.name(), trace.traceId()));
                    confidence += 0.06;
                    break;
                }
            }
        }
        List<KbHit> citations = matching(hits, "deploy", "change", "pool", "config", "release");
        if (!citations.isEmpty()) {
            confidence += 0.1;
        }
        return new Hypothesis(0, title, confidence, rationale, evidence, citations,
                List.of("Diff the latest deploy against the previous version",
                        "Check whether rollback restores latency and error rate",
                        "Confirm feature flags flipped in the same window"));
    }

    private Hypothesis errorPatternHypothesis(CorrelationReport c, List<KbHit> hits) {
        List<Evidence> evidence = new ArrayList<>();
        String blob = signalBlob(c);
        double confidence = 0.2;
        String title = "Application error spike";
        String rationale = "Error and log signals were collected for the service.";
        for (ErrorIssue issue : c.errors()) {
            evidence.add(new Evidence("error", issue.provider(), issue.title(), issue.id()));
        }
        for (LogLine line : c.logs()) {
            if (line.level() != null && line.level().toLowerCase(Locale.ROOT).contains("err")) {
                evidence.add(new Evidence("log", line.provider(), line.message(), line.service()));
            }
        }
        if (containsAny(blob, "timeout", "pool", "exhausted", "connection")) {
            title = "Resource pool exhaustion or downstream timeout";
            rationale = "Error and log text mention timeouts, connection pools, or exhaustion.";
            confidence += 0.3;
        } else if (!c.errors().isEmpty()) {
            confidence += 0.15;
            rationale = "Unresolved error groups overlap the incident window.";
        }
        List<KbHit> citations = matching(hits, "timeout", "pool", "redis", "exhaust", "connection");
        if (!citations.isEmpty()) {
            confidence += 0.12;
        }
        return new Hypothesis(0, title, confidence, rationale, evidence.stream().limit(8).toList(), citations,
                List.of("Open the top error group and compare the stack with the last deploy",
                        "Check saturation metrics for the named dependency",
                        "Search logs for the same exception before the first alert"));
    }

    private Hypothesis dependencyHypothesis(CorrelationReport c, List<KbHit> hits) {
        String blob = signalBlob(c);
        double confidence = 0.18;
        List<Evidence> evidence = new ArrayList<>();
        if (!c.metrics().isEmpty()) {
            evidence.add(new Evidence("metric", c.metrics().getFirst().provider(), c.metrics().getFirst().summary(),
                    c.metrics().getFirst().service()));
            confidence += 0.1;
        }
        if (containsAny(blob, "redis", "cache", "database", "postgres", "downstream", "gateway")) {
            confidence += 0.18;
        }
        List<KbHit> citations = matching(hits, "redis", "cache", "dependency", "downstream", "database");
        if (!citations.isEmpty()) {
            confidence += 0.08;
        }
        return new Hypothesis(0, "Dependency saturation or cache failure", confidence,
                "Metrics and text signals point at a dependency rather than a pure code exception.",
                evidence, citations,
                List.of("Inspect dependency latency and saturation dashboards",
                        "Confirm connection pool limits and wait times",
                        "Check whether a cache flush or failover occurred"));
    }

    private Hypothesis kbHypothesis(CorrelationReport c, List<KbHit> hits) {
        KbHit top = hits.getFirst();
        double confidence = Math.min(0.7, 0.25 + top.score() * 0.5);
        return new Hypothesis(0, "Similar past incident or runbook: " + top.title(), confidence,
                "Knowledge-base search found overlapping runbooks or postmortems. Treat them as leads, not proof.",
                List.of(new Evidence("kb", top.source(), top.excerpt(), top.path())),
                hits.stream().limit(3).toList(),
                List.of("Follow the cited runbook checks in order",
                        "Compare this incident timeline with the cited postmortem",
                        "Record what matched and what did not"));
    }

    private static String buildQuery(CorrelationReport c, String extra) {
        StringBuilder sb = new StringBuilder();
        if (c.service() != null) {
            sb.append(c.service()).append(' ');
        }
        if (extra != null) {
            sb.append(extra).append(' ');
        }
        sb.append(c.summary()).append(' ');
        c.alerts().forEach(a -> sb.append(a.title()).append(' '));
        c.errors().forEach(e -> sb.append(e.title()).append(' ').append(e.sample()).append(' '));
        c.changes().forEach(ch -> sb.append(ch.summary()).append(' '));
        if (c.traces() != null) {
            c.traces().forEach(tr -> sb.append(tr.name()).append(' '));
        }
        return sb.toString();
    }

    private static String signalBlob(CorrelationReport c) {
        return buildQuery(c, "").toLowerCase(Locale.ROOT);
    }

    private static boolean containsAny(String blob, String... needles) {
        for (String needle : needles) {
            if (blob.contains(needle)) {
                return true;
            }
        }
        return false;
    }

    private static List<KbHit> matching(List<KbHit> hits, String... needles) {
        return hits.stream().filter(hit -> {
            String hay = (hit.title() + " " + hit.excerpt()).toLowerCase(Locale.ROOT);
            return containsAny(hay, needles);
        }).limit(3).toList();
    }

    private static double cap(double confidence) {
        double capped = Math.min(0.86, Math.max(0.05, confidence));
        return Math.round(capped * 100.0) / 100.0;
    }
}
