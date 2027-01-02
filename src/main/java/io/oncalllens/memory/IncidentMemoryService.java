package io.oncalllens.memory;

import io.oncalllens.config.AppConfig;
import io.oncalllens.connector.ConnectorRegistry;
import io.oncalllens.connector.OpsConnector;
import io.oncalllens.connector.api.model.Incident;
import io.oncalllens.connector.api.model.KbDocument;
import io.oncalllens.kb.KnowledgeBase;
import io.oncalllens.memory.IncidentMemoryStore.StoredIncident;
import io.oncalllens.model.Models.KbHit;
import io.oncalllens.security.AuthContext;
import io.oncalllens.security.Principal;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class IncidentMemoryService implements AutoCloseable {
    public static final String WEBHOOK_RESOLUTION = "Resolved from webhook";

    private final AppConfig config;
    private final ConnectorRegistry registry;
    private final KnowledgeBase knowledgeBase;
    private final IncidentMemoryStore store;

    public IncidentMemoryService(AppConfig config, ConnectorRegistry registry, KnowledgeBase knowledgeBase) {
        this.config = config;
        this.registry = registry;
        this.knowledgeBase = knowledgeBase;
        this.store = new IncidentMemoryStore(config);
        if (config.demo) {
            seedDemo();
        }
        if (config.memory.retentionDays > 0) {
            purgeExpired();
        }
    }

    public synchronized Map<String, Object> index(String incidentId, String service, String resolution, List<String> teams) {
        Incident incident = find(incidentId);
        String id = incidentId == null || incidentId.isBlank()
                ? (incident == null ? "unknown" : incident.id()) : incidentId;
        String resolvedService = first(service, incident == null ? null : incident.service(), "unknown");
        String title = incident == null
                ? first(resolution, id)
                : first(incident.title(), resolution, id);
        String symptoms = title + " " + resolvedService + " " + nullToEmpty(resolution);
        String report = "Resolved incident " + id + " on " + resolvedService + ". " + title
                + (resolution == null || resolution.isBlank() ? "" : " Resolution: " + resolution);
        List<String> allowed = teams == null || teams.isEmpty() ? config.memory.defaultAllowedTeams : teams;
        StoredIncident stored = new StoredIncident(id, resolvedService, title, symptoms, signature(symptoms),
                changeType(symptoms + " " + (resolution == null ? "" : resolution)),
                resolution == null || resolution.isBlank() ? "unknown" : resolution,
                report, String.join(",", allowed), Instant.now());
        for (StoredIncident existing : store.all()) {
            if (!placeholder(stored.resolution()) && !existing.id().equals(id) && eq(existing.service(), resolvedService)
                    && eq(existing.resolution(), stored.resolution())) {
                return Map.of("ok", true, "incidentId", existing.id(), "service", resolvedService,
                        "indexed", false, "duplicateOf", existing.id());
            }
        }
        store.upsert(stored);
        if (knowledgeBase != null) {
            knowledgeBase.indexDocument(new KbDocument("incident-" + id, "incident-memory", title,
                    "incidents/" + id, report + " What fixed it: " + stored.resolution(), allowed));
        }
        return Map.of("ok", true, "incidentId", id, "service", resolvedService, "indexed", true);
    }

    public Map<String, Object> delete(String incidentId) {
        store.delete(incidentId);
        return Map.of("ok", true, "incidentId", incidentId, "deleted", true);
    }

    public int purgeExpired() {
        if (config.memory.retentionDays <= 0) {
            return 0;
        }
        return store.purgeBefore(Instant.now().minusSeconds(config.memory.retentionDays * 86400L));
    }

    public synchronized List<Map<String, Object>> findSimilar(String service, String symptoms, String errorSignature,
                                                 String changeType, Integer limit) {
        int cap = limit == null || limit <= 0 ? 5 : Math.min(limit, 20);
        String query = String.join(" ", nullToEmpty(service), nullToEmpty(symptoms), nullToEmpty(errorSignature),
                nullToEmpty(changeType));
        List<KbHit> vector = knowledgeBase == null ? List.of() : knowledgeBase.search(query, 12);
        Principal principal = AuthContext.current();
        List<Scored> scored = new ArrayList<>();
        for (StoredIncident incident : store.all()) {
            if (!visible(incident, principal)) {
                continue;
            }
            double score = structured(incident, service, symptoms, errorSignature, changeType);
            score += overlap(searchText(incident), symptoms) * 0.35;
            for (KbHit hit : vector) {
                if (hit.documentId() != null && hit.documentId().contains(incident.id())) {
                    score += hit.score();
                }
            }
            score += store.feedbackBoost(incident.id());
            if (differentCause(incident, symptoms, errorSignature)) {
                score *= 0.35;
            }
            if (staleFix(incident)) {
                score *= 0.4;
            }
            if (score > 0.05) {
                scored.add(new Scored(incident, score));
            }
        }
        scored.sort(Comparator.comparingDouble(Scored::score).reversed());
        List<Map<String, Object>> out = new ArrayList<>();
        for (Scored item : scored.stream().limit(cap).toList()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("incidentId", item.incident().id());
            row.put("service", item.incident().service());
            row.put("title", item.incident().title());
            row.put("resolution", item.incident().resolution());
            row.put("whatFixedIt", staleFix(item.incident())
                    ? "Stale fix, later reverted: " + item.incident().resolution()
                    : item.incident().resolution());
            if (differentCause(item.incident(), symptoms, errorSignature)) {
                row.put("caution", "Similar symptom, different root cause. Do not reuse the old fix without checking.");
            }
            row.put("score", Math.round(item.score() * 1000.0) / 1000.0);
            out.add(row);
        }
        return out;
    }

    public Map<String, Object> feedback(String incidentId, String suggestion, String rating) {
        String normalized = rating == null ? "" : rating.trim().toLowerCase(Locale.ROOT);
        if (!normalized.equals("helpful") && !normalized.equals("wrong")) {
            throw new IllegalArgumentException("rating must be helpful or wrong");
        }
        store.feedback(incidentId, suggestion, normalized);
        return Map.of("ok", true, "incidentId", incidentId, "rating", normalized);
    }

    public List<Map<String, Object>> similarForReport(String service, String symptoms) {
        return findSimilar(service, symptoms, symptoms, null, 3);
    }

    private void seedDemo() {
        store.upsert(new StoredIncident("INC-3902", "checkout-api",
                "checkout-api latency after Redis pool shrink",
                "latency redis pool timeout", "RedisTimeoutException", "config",
                "Restored Redis pool maxTotal to 50 and rolled back checkout-api 2.13.4",
                "Prior checkout-api pool exhaustion", "sre", Instant.parse("2026-06-01T00:00:00Z")));
        store.upsert(new StoredIncident("INC-3510", "payments-api",
                "payments-api certificate expiry",
                "tls certificate expired", "SSLHandshakeException", "certificate",
                "Rotated the payments-api certificate",
                "Prior payments certificate incident", "payments", Instant.parse("2026-04-12T00:00:00Z")));
    }

    private Incident find(String incidentId) {
        if (incidentId == null || incidentId.isBlank() || registry == null) {
            return null;
        }
        for (OpsConnector connector : registry.all()) {
            try {
                var found = connector.getIncident(incidentId);
                if (found.isPresent()) {
                    return found.get();
                }
            } catch (RuntimeException ignored) {
            }
        }
        return null;
    }

    private static boolean visible(StoredIncident incident, Principal principal) {
        if (principal == null || principal.local() || principal.admin()) {
            return true;
        }
        if (incident.teams() == null || incident.teams().isBlank()) {
            return true;
        }
        for (String team : incident.teams().split(",")) {
            if (principal.teams().contains(team.trim())) {
                return true;
            }
        }
        return false;
    }

    static double structured(StoredIncident incident, String service, String symptoms, String errorSignature, String changeType) {
        double score = 0;
        if (eq(incident.service(), service)) {
            score += 0.4;
        }
        score += overlap(searchText(incident), symptoms) * 0.3;
        if (contains(incident.errorSignature(), errorSignature) || contains(errorSignature, incident.errorSignature())) {
            score += 0.2;
        }
        if (eq(incident.changeType(), changeType)) {
            score += 0.1;
        }
        return score;
    }

    private static double overlap(String left, String right) {
        if (left == null || right == null || left.isBlank() || right.isBlank()) {
            return 0;
        }
        String[] tokens = right.toLowerCase(Locale.ROOT).split("\\W+");
        int hit = 0;
        int total = 0;
        String blob = expand(left);
        for (String token : tokens) {
            String expanded = expand(token);
            if (expanded.length() < 3) {
                continue;
            }
            total++;
            if (blob.contains(expanded) || blob.contains(token)) {
                hit++;
            }
        }
        return total == 0 ? 0 : (double) hit / total;
    }

    private static String expand(String text) {
        String lower = text == null ? "" : text.toLowerCase(Locale.ROOT);
        return lower
                .replace("连接池", "pool")
                .replace("超时", "timeout")
                .replace("证书", "certificate")
                .replace("レイテンシ", "latency")
                .replace("プール", "pool")
                .replace("証明書", "certificate");
    }

    private static boolean differentCause(StoredIncident incident, String symptoms, String errorSignature) {
        String querySig = signature(nullToEmpty(symptoms) + " " + nullToEmpty(errorSignature));
        String stored = incident.errorSignature() == null ? "" : incident.errorSignature();
        if (querySig.isBlank() || stored.isBlank()) {
            return false;
        }
        boolean sameFamily = contains(stored, querySig) || contains(querySig, stored)
                || overlap(searchText(incident), symptoms) > 0.6 && eq(incident.changeType(), changeType(symptoms));
        return !sameFamily && overlap(searchText(incident), symptoms) > 0.2;
    }

    private static boolean staleFix(StoredIncident incident) {
        String text = (nullToEmpty(incident.resolution()) + " " + nullToEmpty(incident.report())).toLowerCase(Locale.ROOT);
        return text.contains("reverted") || text.contains("rolled back the fix") || text.contains("later undone");
    }

    private static String signature(String text) {
        String lower = text == null ? "" : text.toLowerCase(Locale.ROOT);
        if (lower.contains("redis") || lower.contains("pool")) {
            return "RedisTimeoutException";
        }
        if (lower.contains("cert") || lower.contains("tls")) {
            return "SSLHandshakeException";
        }
        return lower.length() > 40 ? lower.substring(0, 40) : lower;
    }

    private static String changeType(String text) {
        String lower = text == null ? "" : text.toLowerCase(Locale.ROOT);
        if (lower.contains("pool") || lower.contains("config")) {
            return "config";
        }
        if (lower.contains("deploy") || lower.contains("rollout")) {
            return "deploy";
        }
        if (lower.contains("cert")) {
            return "certificate";
        }
        return "unknown";
    }

    private static String searchText(StoredIncident incident) {
        return nullToEmpty(incident.title()) + " " + nullToEmpty(incident.symptoms()) + " "
                + nullToEmpty(incident.resolution()) + " " + nullToEmpty(incident.report());
    }

    /** Automatic resolutions say nothing about the fix, so sharing one does not make two incidents duplicates. */
    private static boolean placeholder(String resolution) {
        return eq(resolution, "unknown") || eq(resolution, WEBHOOK_RESOLUTION);
    }

    private static boolean eq(String left, String right) {
        return left != null && right != null && left.equalsIgnoreCase(right);
    }

    private static boolean contains(String left, String right) {
        return left != null && right != null && !right.isBlank()
                && left.toLowerCase(Locale.ROOT).contains(right.toLowerCase(Locale.ROOT));
    }

    private static String first(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value;
            }
        }
        return "";
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    private record Scored(StoredIncident incident, double score) {}

    @Override
    public void close() {
        store.close();
    }
}
