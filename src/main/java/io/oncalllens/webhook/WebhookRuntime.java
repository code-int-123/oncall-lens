package io.oncalllens.webhook;

import io.oncalllens.config.AppConfig;
import io.oncalllens.investigate.InvestigationService;
import io.oncalllens.memory.IncidentMemoryService;
import io.oncalllens.security.AuditLog;
import io.oncalllens.security.Principal;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

public final class WebhookRuntime implements AutoCloseable {
    private final AppConfig config;
    private final WebhookInbox inbox;
    private final InvestigationService investigations;
    private final IncidentMemoryService memory;
    private final AuditLog audit;
    private final ArrayBlockingQueue<WebhookEvent> queue;
    private final ExecutorService workers;
    private final Semaphore concurrent;
    private final ConcurrentHashMap<String, Object> incidentLocks = new ConcurrentHashMap<>();
    private volatile boolean running = true;
    private io.oncalllens.bot.IncidentBot bot;

    public void setBot(io.oncalllens.bot.IncidentBot bot) {
        this.bot = bot;
    }

    public WebhookRuntime(AppConfig config, WebhookInbox inbox, InvestigationService investigations,
                          IncidentMemoryService memory, AuditLog audit) {
        this.config = config;
        this.inbox = inbox;
        this.investigations = investigations;
        this.memory = memory;
        this.audit = audit;
        this.queue = new ArrayBlockingQueue<>(Math.max(8, config.webhooks.queueCapacity));
        this.concurrent = new Semaphore(Math.max(1, config.webhooks.maxConcurrent));
        this.workers = Executors.newFixedThreadPool(Math.max(1, config.webhooks.maxConcurrent), r -> {
            Thread thread = new Thread(r, "webhook-worker");
            thread.setDaemon(true);
            return thread;
        });
        inbox.abandonRunning();
        for (String incidentId : inbox.abandonedIncidentIds()) {
            workers.submit(() -> processIncident(incidentId));
        }
        for (int i = 0; i < Math.max(1, config.webhooks.maxConcurrent); i++) {
            workers.submit(this::loop);
        }
    }

    public Map<String, Object> accept(String source, String body, Map<String, String> headers) {
        if (!config.webhooks.enabled) {
            return Map.of("accepted", false, "reason", "webhooks disabled");
        }
        String secret = config.webhooks.secretFor(source);
        if (!WebhookVerifier.verify(secret, body, headers, config.webhooks.allowUnsigned)) {
            if (audit != null) {
                audit.record(Principal.anonymousHttp(), "webhook", Map.of("source", source), "rejected", "bad signature");
            }
            return Map.of("accepted", false, "status", 401, "reason", "bad signature");
        }
        List<WebhookEvent> events = WebhookParser.parse(source, body);
        List<String> accepted = new ArrayList<>();
        List<String> duplicates = new ArrayList<>();
        for (WebhookEvent event : events) {
            boolean inserted = inbox.insert(event);
            if (!inserted) {
                duplicates.add(event.deliveryId());
                continue;
            }
            accepted.add(event.deliveryId());
            if (!queue.offer(event)) {
                workers.submit(() -> processIncident(event.incidentId()));
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("accepted", true);
        out.put("status", 202);
        out.put("deliveries", accepted);
        out.put("duplicates", duplicates);
        out.put("queued", queue.size());
        return out;
    }

    public void drain() {
        WebhookEvent event;
        while ((event = queue.poll()) != null) {
            processIncident(event.incidentId());
        }
    }

    public String investigation(String incidentId) {
        return inbox.investigationJson(incidentId);
    }

    public int deliveryCount() {
        return inbox.deliveryCount();
    }

    public String latestStatus(String incidentId) {
        return inbox.latestStatus(incidentId);
    }

    public int investigationCount(String incidentId) {
        return inbox.completedInvestigations(incidentId);
    }

    private void loop() {
        while (running) {
            try {
                WebhookEvent event = queue.poll(200, TimeUnit.MILLISECONDS);
                if (event != null) {
                    processIncident(event.incidentId());
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            } catch (RuntimeException ignored) {
                // Keep the worker alive.
            }
        }
    }

    private void processIncident(String incidentId) {
        if (incidentId == null || incidentId.isBlank()) {
            return;
        }
        Object lock = incidentLocks.computeIfAbsent(incidentId, key -> new Object());
        String key;
        WebhookEvent latest;
        synchronized (lock) {
            try {
                if (config.webhooks.orderWaitMs > 0) {
                    Thread.sleep(config.webhooks.orderWaitMs);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
            List<WebhookEvent> ordered = inbox.ordered(incidentId);
            if (ordered.isEmpty()) {
                return;
            }
            latest = ordered.getLast();
            WebhookEvent trigger = null;
            for (WebhookEvent event : ordered) {
                if (event.triggered()) {
                    trigger = event;
                }
            }
            if (latest.resolved() && inbox.running(incidentId)) {
                inbox.markResolvedDuring(incidentId);
            }
            if (trigger == null) {
                if (latest.resolved() && memory != null) {
                    memory.index(incidentId, latest.service(), IncidentMemoryService.WEBHOOK_RESOLUTION, List.of());
                }
                if (latest.resolved()) {
                    notifyBot(latest, "resolved", "", true);
                }
                return;
            }
            if (inbox.running(incidentId)) {
                inbox.markPendingRetrigger(incidentId);
                return;
            }
            int completed = inbox.completedInvestigations(incidentId);
            int generations = inbox.triggerGenerations(incidentId);
            if (completed >= generations || !latest.triggered()) {
                if (latest.resolved() && memory != null) {
                    memory.index(incidentId, latest.service(), IncidentMemoryService.WEBHOOK_RESOLUTION, List.of());
                }
                if (latest.resolved()) {
                    notifyBot(latest, "resolved", "", true);
                }
                return;
            }
            inbox.consumePendingRetrigger(incidentId);
            key = incidentId + "-inv-" + (completed + 1);
            inbox.markRunning(key, incidentId, latest.service());
        }
        boolean acquired = false;
        try {
            concurrent.acquire();
            acquired = true;
            Map<String, Object> result = investigations.investigate(incidentId, latest.service(), latest.title(), false);
            String status = Boolean.TRUE.equals(result.get("partial")) ? "partial" : "complete";
            inbox.saveInvestigation(key, incidentId, latest.service(), status,
                    String.valueOf(result.getOrDefault("mode", "webhook")),
                    io.oncalllens.json.Jsons.stringify(result.get("report")),
                    io.oncalllens.json.Jsons.stringify(result.get("audit")));
            notifyBot(latest, latest.status(), String.valueOf(result.get("report")), false);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            inbox.saveInvestigation(key, incidentId, latest.service(), "abandoned", "error", "{}", "[]");
        } catch (RuntimeException e) {
            inbox.saveInvestigation(key, incidentId, latest.service(), "abandoned", "error", "{}", "[]");
        } finally {
            if (acquired) {
                concurrent.release();
            }
        }
        if (latest.triggered()
                && inbox.completedInvestigations(incidentId) < inbox.triggerGenerations(incidentId)
                && !inbox.running(incidentId)) {
            workers.submit(() -> processIncident(incidentId));
        }
        List<WebhookEvent> after = inbox.ordered(incidentId);
        if (memory != null && !after.isEmpty() && after.getLast().resolved()) {
            memory.index(incidentId, latest.service(), IncidentMemoryService.WEBHOOK_RESOLUTION, List.of());
        }
    }

    private void notifyBot(WebhookEvent latest, String status, String report, boolean statusUpdate) {
        if (bot == null || latest == null || (statusUpdate && !config.bot.postUpdates)) {
            return;
        }
        try {
            bot.onIncident(latest.incidentId(), latest.service(), latest.title(), status, report);
        } catch (RuntimeException ignored) {
            // Channel posting must not abandon a finished investigation.
        }
    }

    @Override
    public void close() {
        running = false;
        workers.shutdownNow();
        inbox.close();
    }
}
