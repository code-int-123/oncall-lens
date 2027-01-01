package io.oncalllens.connector.demo;

import io.oncalllens.connector.api.model.Alert;
import io.oncalllens.connector.api.model.ChangeEvent;
import io.oncalllens.connector.api.model.CmdbCi;
import io.oncalllens.connector.api.model.ChatMessage;
import io.oncalllens.connector.api.model.ErrorIssue;
import io.oncalllens.connector.api.model.Incident;
import io.oncalllens.connector.api.model.LogLine;
import io.oncalllens.connector.api.model.MetricPoint;
import io.oncalllens.connector.api.model.MetricSnapshot;
import io.oncalllens.connector.api.model.Ticket;
import io.oncalllens.connector.api.model.TimelineEvent;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Invented LumenCart production data. Timestamps are relative to the clock so
 * demo windows always include the active incident.
 */
public final class DemoCatalog {
    public static final String INCIDENT_ID = "INC-4821";
    public static final String SERVICE = "checkout-api";
    public static final String CHANNEL = "inc-4821";

    private final Clock clock;

    public DemoCatalog(Clock clock) {
        this.clock = clock;
    }

    public Instant now() {
        return clock.instant();
    }

    public Instant t(int minutesAgo) {
        return now().minusSeconds(minutesAgo * 60L);
    }

    public List<Alert> alerts() {
        return List.of(
                new Alert("PD-4821", "pagerduty", "checkout-api p99 latency above 2s", SERVICE, "critical", "triggered",
                        t(38), "https://pagerduty.examplecorp.com/incidents/PD-4821", Map.of("env", "prod")),
                new Alert("OG-991", "opsgenie", "payments-api timeout rate elevated", "payments-api", "warning", "open",
                        t(36), "https://opsgenie.examplecorp.com/alert/OG-991", Map.of("team", "payments")),
                new Alert("DD-2201", "datadog", "checkout-api error rate > 10%", SERVICE, "critical", "alert",
                        t(37), "https://app.datadoghq.examplecorp.com/monitors/2201", Map.of("env", "prod")),
                new Alert("GF-17", "grafana", "Redis command latency high on checkout cache", SERVICE, "warning", "firing",
                        t(35), "https://grafana.examplecorp.com/alerting/GF-17", Map.of("datasource", "prometheus")),
                new Alert("PD-4700", "pagerduty", "catalog-api disk usage warning", "catalog-api", "info", "acknowledged",
                        t(180), "https://pagerduty.examplecorp.com/incidents/PD-4700", Map.of("env", "prod"))
        );
    }

    public Incident incident() {
        List<TimelineEvent> timeline = List.of(
                new TimelineEvent(t(45), "deploy", "checkout-api 2.14.0 rolled out to prod", "ci-bot"),
                new TimelineEvent(t(40), "metric", "Redis pool wait time climbed above 250ms", "grafana"),
                new TimelineEvent(t(38), "alert", "PagerDuty PD-4821 triggered for p99 latency", "pagerduty"),
                new TimelineEvent(t(37), "error", "Sentry issue CHECKOUT-1842 RedisTimeoutException", "sentry"),
                new TimelineEvent(t(34), "chat", "On-call opened #inc-4821 and paged payments", "alex"),
                new TimelineEvent(t(20), "note", "Rolled traffic to previous checkout-api replica set; latency still high", "sam")
        );
        return new Incident(
                INCIDENT_ID,
                "pagerduty",
                "Checkout latency and payment timeouts after checkout-api 2.14.0",
                SERVICE,
                "critical",
                "triggered",
                t(38),
                List.of("alex@examplecorp.com", "sam@examplecorp.com"),
                List.of(
                        "Customer checkout spinning after pay click.",
                        "Suspect Redis pool change in 2.14.0; previous pool size was 50."
                ),
                timeline,
                "https://pagerduty.examplecorp.com/incidents/PD-4821"
        );
    }

    public List<ErrorIssue> errors() {
        return List.of(
                new ErrorIssue("CHECKOUT-1842", "sentry", "RedisTimeoutException: timeout waiting for idle object",
                        SERVICE, "PaymentAuthorizer.authorize", 186, t(6),
                        "https://sentry.examplecorp.com/issues/CHECKOUT-1842",
                        "redis.clients.jedis.exceptions.JedisConnectionException: Could not get a resource from the pool"),
                new ErrorIssue("PAY-441", "sentry", "PaymentGatewayTimeout after 1500ms",
                        "payments-api", "GatewayClient.charge", 42, t(8),
                        "https://sentry.examplecorp.com/issues/PAY-441",
                        "upstream checkout-api cancelled request while waiting on cart lock"),
                new ErrorIssue("DDLOG-9", "datadog", "pool exhausted: checkout-redis maxTotal=8",
                        SERVICE, "RedisPool", 97, t(5),
                        "https://app.datadoghq.examplecorp.com/logs",
                        "ERROR checkout-api redis pool exhausted waiters=41 maxTotal=8")
        );
    }

    public List<LogLine> logs() {
        return List.of(
                new LogLine(t(40), SERVICE, "WARN", "redis pool wait 312ms exceeded budget 50ms", "loki"),
                new LogLine(t(38), SERVICE, "ERROR", "Could not get a resource from the pool; maxTotal=8", "loki"),
                new LogLine(t(37), SERVICE, "ERROR", "PaymentAuthorizer failed: RedisTimeoutException", "datadog"),
                new LogLine(t(33), "payments-api", "WARN", "charge aborted: checkout-api 504", "datadog"),
                new LogLine(t(12), SERVICE, "ERROR", "pool exhausted: maxTotal=8 active=8 waiters=36", "loki")
        );
    }

    public MetricSnapshot checkoutMetrics() {
        Instant end = now();
        Instant start = t(60);
        List<MetricPoint> points = List.of(
                new MetricPoint("http_request_duration_p99_seconds", 2.8, "seconds", t(10)),
                new MetricPoint("http_error_rate", 0.14, "ratio", t(10)),
                new MetricPoint("redis_pool_wait_seconds", 0.41, "seconds", t(10)),
                new MetricPoint("redis_pool_active", 8, "connections", t(10)),
                new MetricPoint("deploy_info", 2.14, "version", t(45))
        );
        return new MetricSnapshot(SERVICE, "grafana", start, end, points,
                "p99 latency 2.8s, error rate 14%, Redis pool saturated at maxTotal=8 after the 2.14.0 deploy.");
    }

    public List<ChangeEvent> changes() {
        return List.of(
                new ChangeEvent("DEP-2140", "demo", SERVICE, "deploy",
                        "checkout-api 2.14.0: reduced Redis pool maxTotal from 50 to 8", t(45), "ci-bot"),
                new ChangeEvent("CFG-778", "demo", SERVICE, "config",
                        "Feature flag cart-lock-v2 enabled in prod", t(120), "sam"),
                new ChangeEvent("DEP-2099", "demo", "catalog-api", "deploy",
                        "catalog-api 5.3.1 routine release", t(300), "ci-bot")
        );
    }

    public List<Ticket> tickets() {
        return List.of(
                new Ticket("LC-18421", "zendesk", "Checkout spinner after Pay — card not charged", "open", SERVICE, "high",
                        t(25), "https://lumencart.zendesk.examplecorp.com/tickets/18421",
                        "Customer cannot complete checkout; page spins after Pay."),
                new Ticket("JSM-331", "jira", "INC: checkout-api latency and payment timeouts", "In Progress", SERVICE, "Highest",
                        t(30), "https://jira.examplecorp.com/browse/JSM-331",
                        "Linked to PD-4821. Started after 2.14.0 deploy."),
                new Ticket("LC-18390", "zendesk", "Where is my invoice PDF?", "pending", "billing", "low",
                        t(400), "https://lumencart.zendesk.examplecorp.com/tickets/18390",
                        "Unrelated billing question.")
        );
    }

    public List<CmdbCi> cmdb() {
        return List.of(
                new CmdbCi("ci-checkout-api", "checkout-api", "cmdb_ci_appl", "operational",
                        "LumenCart checkout service", "10.0.12.21", "checkout-api.lumencart.example", "demo"),
                new CmdbCi("ci-checkout-redis", "checkout-redis", "cmdb_ci_db_instance", "operational",
                        "Redis cache used by checkout-api", "10.0.12.40", "checkout-redis.lumencart.example", "demo")
        );
    }

    public List<ChatMessage> chat() {
        List<ChatMessage> messages = new ArrayList<>();
        messages.add(new ChatMessage(t(34), CHANNEL, "alex", "PD-4821 firing. checkout-api p99 > 2s. Opening incident."));
        messages.add(new ChatMessage(t(32), CHANNEL, "sam", "Sentry CHECKOUT-1842 is RedisTimeoutException in PaymentAuthorizer."));
        messages.add(new ChatMessage(t(28), CHANNEL, "alex", "2.14.0 went out 45m ago. Diff shows redis pool maxTotal 50 -> 8."));
        messages.add(new ChatMessage(t(20), CHANNEL, "sam", "Rolled replica set back; pool config still 8. Latency still high."));
        messages.add(new ChatMessage(t(10), CHANNEL, "alex", "Zendesk tickets arriving: checkout spinner after Pay."));
        messages.add(new ChatMessage(t(8), CHANNEL, "sam",
                "Page alex@examplecorp.com and roll back Redis pool. Phone 415-555-0142."));
        return messages;
    }
}
