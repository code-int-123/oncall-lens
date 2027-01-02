package io.oncalllens.analysis;

import io.oncalllens.kb.KnowledgeBase;
import io.oncalllens.connector.api.model.Alert;
import io.oncalllens.connector.api.model.ChangeEvent;
import io.oncalllens.model.Models.CorrelationReport;
import io.oncalllens.connector.api.model.ErrorIssue;
import io.oncalllens.model.Models.Evidence;
import io.oncalllens.model.Models.Hypothesis;
import io.oncalllens.model.Models.KbHit;
import io.oncalllens.connector.api.model.LogLine;
import io.oncalllens.model.Models.RootCauseReport;
import io.oncalllens.connector.api.model.TraceEvent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Ranks hypotheses from correlated signals and knowledge-base hits.
 * Confidence is capped below 1.0; this never claims certainty.
 */
public final class RootCauseAnalyzer {
    public static final String DISCLAIMER =
            "These are ranked hypotheses, not confirmed root causes. Confidence is an estimate from overlapping signals "
                    + "and cited sources. Verify each item with the recommended checks before acting.";

    private static final Pattern OOM_WORD = Pattern.compile("\\boom(?:-?kill\\w*)?\\b");
    private static final Pattern GATEWAY_STATUS = Pattern.compile("\\b50[234]\\b");

    private final KnowledgeBase knowledgeBase;
    private io.oncalllens.topology.TopologyService topology;
    private io.oncalllens.memory.IncidentMemoryService memory;

    public RootCauseAnalyzer(KnowledgeBase knowledgeBase) {
        this.knowledgeBase = knowledgeBase;
    }

    public void setTopology(io.oncalllens.topology.TopologyService topology) {
        this.topology = topology;
    }

    public void setMemory(io.oncalllens.memory.IncidentMemoryService memory) {
        this.memory = memory;
    }

    public RootCauseReport suggest(CorrelationReport correlation, String extraContext) {
        String query = buildQuery(correlation, extraContext);
        List<KbHit> hits = knowledgeBase.search(query, 6);
        List<Hypothesis> hypotheses = new ArrayList<>();

        if (!hasOperationalSignal(correlation)) {
            return new RootCauseReport(DISCLAIMER, correlation.service(), correlation.windowStart(), correlation.windowEnd(),
                    List.of(new Hypothesis(1, "unknown", 0.0,
                            "No alert, error, log, change, trace, or metric signal was available, so the cause is unknown.",
                            List.of(), List.of(),
                            List.of("Widen the time window", "Confirm the service name", "Restore the missing sources"))),
                    List.of());
        }

        hypotheses.add(signalHypothesis(correlation, hits));
        hypotheses.add(changeHypothesis(correlation, hits));
        hypotheses.add(errorPatternHypothesis(correlation, hits));
        hypotheses.add(dependencyHypothesis(correlation, hits));
        if (!hits.isEmpty() && hasOperationalSignal(correlation)) {
            hypotheses.add(kbHypothesis(correlation, hits));
        }

        Hypothesis topologyHypothesis = topologyHypothesis(correlation);
        if (topologyHypothesis != null) {
            hypotheses.add(topologyHypothesis);
        }
        hypotheses.removeIf(h -> h == null || h.confidence() < 0.35 || h.evidence().isEmpty());
        hypotheses.sort(Comparator.comparingDouble(Hypothesis::confidence).reversed());
        List<Hypothesis> ranked = new ArrayList<>();
        int rank = 1;
        for (Hypothesis h : hypotheses) {
            ranked.add(new Hypothesis(rank++, h.title(), cap(h.confidence()), h.rationale(), h.evidence(), h.citations(), h.nextChecks()));
        }
        if (ranked.isEmpty()) {
            ranked.add(new Hypothesis(1, "unknown", 0.0,
                    "The available signals do not support a root-cause hypothesis.",
                    List.of(), List.of(), List.of("Widen the time window", "Confirm the service name", "Ingest more runbooks")));
        }
        return new RootCauseReport(DISCLAIMER, correlation.service(), correlation.windowStart(), correlation.windowEnd(),
                ranked, hits);
    }

    private static boolean hasOperationalSignal(CorrelationReport c) {
        return !c.alerts().isEmpty() || !c.errors().isEmpty() || !c.logs().isEmpty() || !c.changes().isEmpty()
                || (c.traces() != null && !c.traces().isEmpty()) || !c.metrics().isEmpty();
    }

    private Hypothesis signalHypothesis(CorrelationReport c, List<KbHit> hits) {
        String blob = signalBlob(c);
        String title = null;
        String rationale = null;
        List<Signal> signals = signals(c);
        List<String> lines = signals.stream().map(Signal::text).toList();
        CauseSignatures.Match match = CauseSignatures.cause(lines);
        NamedSignal named = match == null ? namedSignal(blob) : null;
        double confidence = 0.62;
        if (match != null) {
            confidence = 0.70;
        } else if (named == null) {
            match = CauseSignatures.symptom(lines);
        }
        if (match != null) {
            title = match.signature().title();
            rationale = match.signature().rationale();
        } else if (named != null) {
            title = named.title();
            rationale = named.rationale();
            confidence = 0.70;
        } else if (containsAny(blob, "outofmemory", "memory leak") || OOM_WORD.matcher(blob).find()) {
            title = "Memory leak or OOM kill";
            rationale = "Logs or alerts mention an out-of-memory kill or a leak.";
        } else if (containsAny(blob, "certificate", "cert expired", "x509", "tls handshake")) {
            title = "Certificate expiry";
            rationale = "Signals mention an expired certificate or TLS handshake failure.";
        } else if (containsAny(blob, "throttl", "noisy neighbour", "noisy neighbor", "cpu limit")) {
            title = "CPU throttling or noisy neighbour";
            rationale = "Signals mention CPU throttling or contention from a neighbour.";
        } else if (containsAny(blob, "upstream", "5xx") || GATEWAY_STATUS.matcher(blob).find()) {
            title = "Dependency outage";
            rationale = "Signals mention upstream 5xx responses or a dependency outage.";
        } else if (containsAny(blob, "pool", "exhausted", "too many connections")) {
            title = "Connection pool exhaustion";
            rationale = "Signals mention pool exhaustion or refused connections.";
        } else if (containsAny(blob, "retry storm", "retry amplification", "retries amplified")) {
            title = "Retry storm amplifying a smaller fault";
            rationale = "Signals mention retries amplifying the original fault.";
        } else if (containsAny(blob, "regex", "waf rule", "catastrophic backtracking")) {
            title = "Bad WAF or regex rule";
            rationale = "Signals mention a regex or WAF rule change before the CPU spike.";
        } else if (containsAny(blob, "route withdrawn", "routes removed", "unreachable", "bgp")) {
            title = "Route or config push removed reachability";
            rationale = "Signals mention withdrawn routes or a config push that made services unreachable.";
        } else if (containsAny(blob, "agent update", "content update", "fleet crash")) {
            title = "Bad agent or content update";
            rationale = "Signals mention a fleet-wide agent or content update before hosts crashed.";
        } else if (containsAny(blob, "storage restart", "volume remount", "storage subsystem")) {
            title = "Storage subsystem restart";
            rationale = "Signals mention a storage restart that ran longer than expected.";
        }
        if (title == null) {
            return null;
        }
        List<Evidence> evidence = new ArrayList<>();
        if (match != null) {
            // Cite the line that named the cause first, not whichever line happened to arrive first.
            evidence.add(signals.get(match.line()).evidence());
        }
        if (!c.alerts().isEmpty()) {
            Alert alert = c.alerts().getFirst();
            evidence.add(new Evidence("alert", alert.provider(), alert.title(), alert.id()));
        }
        if (!c.logs().isEmpty()) {
            evidence.add(new Evidence("log", c.logs().getFirst().provider(), c.logs().getFirst().message(), c.logs().getFirst().service()));
        }
        if (!c.errors().isEmpty()) {
            evidence.add(new Evidence("error", c.errors().getFirst().provider(), c.errors().getFirst().title(), c.errors().getFirst().id()));
        }
        return new Hypothesis(0, title, confidence, rationale, evidence.stream().distinct().toList(), matching(hits, title.toLowerCase(Locale.ROOT).split(" ")),
                List.of("Confirm the cited signal on the live system", "Check whether the symptom stops after mitigation"));
    }

    private static NamedSignal namedSignal(String blob) {
        if (containsAny(blob, "consumer lag", "rebalance storm", "consumer rebalance")) {
            return new NamedSignal("Kafka consumer lag or rebalance storm",
                    "Signals mention consumer lag or a rebalance storm.");
        }
        if (containsAny(blob, "under-replicated", "under replicated", "broker down", "isr shrink")) {
            return new NamedSignal("Kafka broker down with under-replicated partitions",
                    "Signals mention a down broker or under-replicated partitions.");
        }
        if (containsAny(blob, "deadlock", "lock contention", "lock wait timeout")) {
            return new NamedSignal("Postgres lock contention or deadlock",
                    "Signals mention lock waits or a deadlock.");
        }
        if (containsAny(blob, "replication lag", "replica lag")) {
            return new NamedSignal("Postgres replication lag",
                    "Signals mention replica lag behind the primary.");
        }
        if (containsAny(blob, "redis eviction", "evicted_keys", "redis oom", "maxmemory")) {
            return new NamedSignal("Redis eviction or Redis OOM",
                    "Signals mention Redis evictions or a Redis out-of-memory condition.");
        }
        if (containsAny(blob, "inode", "inode exhaustion")) {
            return new NamedSignal("Inode exhaustion",
                    "Signals mention inode exhaustion rather than a full disk.");
        }
        if (containsAny(blob, "disk full", "no space left", "filesystem full")) {
            return new NamedSignal("Disk full on a node",
                    "Signals mention a full filesystem.");
        }
        if (containsAny(blob, "dns resolution", "nxdomain", "name resolution", "unknown host")) {
            return new NamedSignal("DNS resolution failure",
                    "Signals mention failed name resolution.");
        }
        if (containsAny(blob, "health check flap", "health-check flap", "unhealthy target", "target group flap")) {
            return new NamedSignal("Load balancer health-check flapping",
                    "Signals mention a load balancer health check moving in and out of healthy.");
        }
        if (containsAny(blob, "cron job", "batch job", "scheduled batch", "noisy cron")) {
            return new NamedSignal("Noisy cron or batch job",
                    "Signals mention a scheduled job at a fixed time.");
        }
        if (containsAny(blob, "thread pool", "thread-pool", "rejected execution")) {
            return new NamedSignal("Thread-pool exhaustion",
                    "Signals mention a saturated thread pool or rejected tasks.");
        }
        if (containsAny(blob, "gc pause", "garbage collection", "stop-the-world")) {
            return new NamedSignal("JVM GC pauses",
                    "Signals mention long garbage-collection pauses.");
        }
        if (containsAny(blob, "rotation gone wrong", "secret rotation", "cert rotation", "failed rotation")) {
            return new NamedSignal("Certificate or secret rotation gone wrong",
                    "Signals mention a failed certificate or secret rotation.");
        }
        if (containsAny(blob, "quota exceeded", "service quota", "cloud quota", "limit exceeded")) {
            return new NamedSignal("Cloud quota or limit hit",
                    "Signals mention a cloud quota or account limit.");
        }
        if (containsAny(blob, "autoscal", "hpa lag", "scale-out lag", "not keeping up")) {
            return new NamedSignal("Autoscaling not keeping up",
                    "Signals mention scale-out lagging behind load.");
        }
        if (containsAny(blob, "cdn misconfig", "edge misconfig", "cdn cache", "origin shield")) {
            return new NamedSignal("CDN or edge misconfiguration",
                    "Signals mention a CDN or edge configuration fault.");
        }
        if (containsAny(blob, "market open", "market-open", "opening auction")) {
            return new NamedSignal("Market-open traffic spike",
                    "Signals mention the market-open traffic spike.");
        }
        if (containsAny(blob, "batch overrun", "end-of-day batch overrun", "eod overrun")) {
            return new NamedSignal("End-of-day batch overrun",
                    "Signals mention an end-of-day batch that overran its window.");
        }
        if (containsAny(blob, "end-of-day", "eod batch", "missing its cut-off", "missing cutoff")) {
            return new NamedSignal("Delayed end-of-day batch missing its cut-off",
                    "Signals mention an end-of-day batch that missed its cut-off.");
        }
        if (containsAny(blob, "bad load", "reference-data bad load", "refdata bad load")) {
            return new NamedSignal("Reference-data bad load",
                    "Signals mention a bad reference-data load propagating downstream.");
        }
        if (containsAny(blob, "reference data", "reference-data", "refdata")) {
            return new NamedSignal("Reference-data feed late or corrupted",
                    "Signals mention a late or corrupted reference-data feed.");
        }
        if (containsAny(blob, "fix session", "fix disconnect", "fix reconnect")) {
            return new NamedSignal("FIX session disconnect and reconnect loop",
                    "Signals mention a FIX session reconnect loop.");
        }
        if (containsAny(blob, "settlement file late", "settlement file")) {
            return new NamedSignal("Settlement file late",
                    "Signals mention a settlement file that arrived after the cut-off.");
        }
        if (containsAny(blob, "settlement job", "settlement failed", "bad settlement record")) {
            return new NamedSignal("Settlement job failed on a bad record",
                    "Signals mention a settlement job failing on a bad record.");
        }
        if (containsAny(blob, "market-data feed gap", "market data feed gap", "feed gap", "market-data gap")) {
            return new NamedSignal("Market-data feed gap",
                    "Signals mention a gap in the market-data feed.");
        }
        if (containsAny(blob, "payment gateway", "gateway certificate", "certificate expiry")) {
            return new NamedSignal("Certificate expiry on a payment gateway",
                    "Signals mention an expired certificate on a payment gateway.");
        }
        return null;
    }

    private record NamedSignal(String title, String rationale) {}

    private Hypothesis changeHypothesis(CorrelationReport c, List<KbHit> hits) {
        List<Evidence> evidence = new ArrayList<>();
        double confidence = 0.22;
        String title = "Recent deploy or config change";
        String rationale = "No change events were found in the window.";
        if (!c.changes().isEmpty()) {
            ChangeEvent change = relevantChange(c);
            evidence.add(new Evidence("change", change.provider(), change.summary(), change.id()));
            boolean explains = changeExplainsSignals(c, change);
            if (explains) {
                confidence += 0.28;
                rationale = "A change landed shortly before the incident window: " + change.summary();
                title = "Regression introduced by " + change.kind() + " " + change.id();
            } else {
                confidence = 0.28;
                rationale = "A change was nearby, but the alert and log text point at a different cause: " + change.summary();
                title = "Nearby change, weaker than the operational signals";
            }
            if (!c.alerts().isEmpty()) {
                Alert alert = c.alerts().getFirst();
                evidence.add(new Evidence("alert", alert.provider(), alert.title(), alert.id()));
                if (explains) {
                    confidence += 0.08;
                }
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

    private static ChangeEvent relevantChange(CorrelationReport c) {
        ChangeEvent best = c.changes().getFirst();
        ChangeEvent serviceMatch = null;
        for (ChangeEvent change : c.changes()) {
            boolean sameService = change.service() != null && c.service() != null
                    && change.service().toLowerCase(Locale.ROOT).contains(c.service().toLowerCase(Locale.ROOT));
            if (sameService && changeExplainsSignals(c, change)) {
                return change;
            }
            if (sameService && serviceMatch == null) {
                serviceMatch = change;
            }
        }
        return serviceMatch == null ? best : serviceMatch;
    }

    private static boolean changeExplainsSignals(CorrelationReport c, ChangeEvent change) {
        String signals = signalBlob(c).toLowerCase(Locale.ROOT);
        String summary = change.summary() == null ? "" : change.summary().toLowerCase(Locale.ROOT);
        if (containsAny(signals, "pool", "exhausted", "too many connections")
                && !containsAny(summary, "pool", "exhaust", "redis", "connection", "maxTotal")) {
            return false;
        }
        if (containsAny(signals, "certificate", "cert expired", "x509", "tls handshake")
                && !containsAny(summary, "certificate", "cert", "tls", "x509")) {
            return false;
        }
        if ((containsAny(signals, "outofmemory", "memory leak") || OOM_WORD.matcher(signals).find())
                && !containsAny(summary, "memory", "oom", "heap", "leak")) {
            return false;
        }
        if ((containsAny(signals, "upstream", "5xx", "retry storm") || GATEWAY_STATUS.matcher(signals).find())
                && !containsAny(summary, "upstream", "dependency", "retry", "503", "502")) {
            return false;
        }
        if (containsAny(signals, "regex", "waf rule", "catastrophic backtracking")
                && !containsAny(summary, "regex", "waf", "rule")) {
            return false;
        }
        if (containsAny(signals, "route withdrawn", "routes removed", "unreachable", "bgp")
                && !containsAny(summary, "route", "bgp", "unreachable", "config push")) {
            return false;
        }
        if (containsAny(signals, "agent update", "content update", "fleet crash")
                && !containsAny(summary, "agent", "content update", "fleet")) {
            return false;
        }
        if (containsAny(signals, "storage restart", "volume remount", "storage subsystem")
                && !containsAny(summary, "storage", "volume", "restart")) {
            return false;
        }
        CauseSignatures.Match match = CauseSignatures.cause(signals(c).stream().map(Signal::text).toList());
        if (match != null ? !match.signature().relatesTo(summary)
                : namedSignal(signals) != null && namedSignal(summary) == null) {
            return false;
        }
        if (c.service() != null && change.service() != null
                && !change.service().toLowerCase(Locale.ROOT).contains(c.service().toLowerCase(Locale.ROOT))
                && !summary.contains(c.service().toLowerCase(Locale.ROOT))) {
            return false;
        }
        return true;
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

    private Hypothesis topologyHypothesis(CorrelationReport correlation) {
        if (topology == null || correlation.service() == null || correlation.service().isBlank()) {
            return null;
        }
        List<String> dependencies = topology.downstream(correlation.service(), correlation.windowEnd());
        if (dependencies.isEmpty()) {
            return null;
        }
        String blob = signalBlob(correlation);
        String chosen = null;
        for (String candidate : dependencies) {
            if (blob.contains(candidate.toLowerCase(Locale.ROOT))) {
                chosen = candidate;
                break;
            }
        }
        if (chosen == null) {
            return null;
        }
        List<String> blast = topology.blastRadius(correlation.service(), correlation.windowEnd());
        return new Hypothesis(0, "Upstream dependency " + chosen,
                blob.contains(chosen.toLowerCase(Locale.ROOT)) ? 0.58 : 0.4,
                "Topology places " + chosen + " as a dependency of " + correlation.service()
                        + ". Blast radius includes " + String.join(", ", blast) + ".",
                List.of(new Evidence("topology", "topology", "upstream " + chosen, chosen)),
                List.of(),
                List.of("Inspect " + chosen + " before changing " + correlation.service(),
                        "Check dependents: " + String.join(", ", blast)));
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
        c.logs().forEach(line -> sb.append(line.message() == null ? "" : line.message()).append(' '));
        c.chat().forEach(message -> sb.append(message.text() == null ? "" : message.text()).append(' '));
        c.tickets().forEach(ticket -> sb.append(ticket.title() == null ? "" : ticket.title()).append(' ')
                .append(ticket.snippet() == null ? "" : ticket.snippet()).append(' '));
        if (c.traces() != null) {
            c.traces().forEach(tr -> sb.append(tr.name()).append(' '));
        }
        return sb.toString();
    }

    private static String signalBlob(CorrelationReport c) {
        StringBuilder sb = new StringBuilder();
        if (c.service() != null) {
            sb.append(c.service()).append('\n');
        }
        // The correlation summary is left out: its counts ("503 log lines") read like status codes.
        signals(c).stream().map(Signal::text).filter(text -> !CauseSignatures.healthy(text))
                .forEach(text -> sb.append(text).append('\n'));
        c.changes().forEach(change -> sb.append(text(change.summary())).append('\n'));
        return sb.toString().toLowerCase(Locale.ROOT);
    }

    /** One line of operational text with the evidence entry that cites it. */
    private record Signal(String text, Evidence evidence) {}

    private static List<Signal> signals(CorrelationReport c) {
        List<Signal> out = new ArrayList<>();
        c.alerts().forEach(a -> add(out, a.title(), new Evidence("alert", a.provider(), a.title(), a.id())));
        c.errors().forEach(e -> {
            Evidence evidence = new Evidence("error", e.provider(), e.title(), e.id());
            add(out, e.title(), evidence);
            add(out, e.sample(), evidence);
        });
        c.logs().forEach(line -> add(out, line.message(),
                new Evidence("log", line.provider(), line.message(), line.service())));
        c.chat().forEach(message -> add(out, message.text(),
                new Evidence("chat", "chat", message.text(), message.channel())));
        c.tickets().forEach(ticket -> {
            Evidence evidence = new Evidence("ticket", ticket.provider(), ticket.title(), ticket.id());
            add(out, ticket.title(), evidence);
            add(out, ticket.snippet(), evidence);
        });
        if (c.traces() != null) {
            c.traces().forEach(trace -> add(out, trace.name(),
                    new Evidence("trace", trace.provider(), trace.name(), trace.traceId())));
        }
        return out;
    }

    private static void add(List<Signal> out, String text, Evidence evidence) {
        if (text != null && !text.isBlank()) {
            out.add(new Signal(text, evidence));
        }
    }

    private static String text(String value) {
        return value == null ? "" : value;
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
