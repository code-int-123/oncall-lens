package io.oncalllens.analysis;

import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Recognises causes from the messages that runtimes, databases, brokers, and clouds actually print.
 * Each pattern is matched against one line at a time. Causes are tried before symptoms, so a pool timeout
 * or a 503 does not hide the lock or DNS failure behind it.
 */
final class CauseSignatures {
    private static final double LONG_PAUSE_MS = 500;
    private static final Pattern GC_LINE = Pattern.compile(
            "\\bgc\\b|garbage collect|\\bpause (?:full|young|remark|cleanup)|threads were stopped|stop-the-world",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern DURATION = Pattern.compile("(\\d+(?:\\.\\d+)?)\\s*(ms|secs?|seconds?|s)\\b",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern ROTATION = Pattern.compile("\\brotat(?:e|ed|es|ing|ion)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern AUTH_FAILURE = Pattern.compile(
            "authentication failed|login failed|access denied|invalid (?:credentials|password|token|signature)"
                    + "|\\b401\\b|unauthori[sz]ed|invalidclienttokenid|password did not match",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern HEALTHY = Pattern.compile(
            "\\b(?:completed?|passed|succeeded|success(?:ful(?:ly)?)?|renewed|finished|started|ready|healthy|recovered"
                    + "|resized|loaded|connected|up to date|no \\w+ needed)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern UNHEALTHY = Pattern.compile(
            "fail|error|exce(?:ed|ption)|exhaust|expired|time(?:d)?[ -]?out|denied|refused|reject|unable|cannot|could not"
                    + "|\\bnot (?:ready|healthy|available|completed?|started|connected)|kill|crash|panic|fatal|unhealthy"
                    + "|throttl|missing|\\blost\\b|\\bdown\\b|unreachable|\\blate\\b|corrupt|evict|\\bfull\\b|overrun|\\bbad\\b",
            Pattern.CASE_INSENSITIVE);

    private static final Signature ROTATION_FAILED = new Signature("Certificate or secret rotation gone wrong",
            "Authentication started failing around a credential rotation.", null, "rotat", "secret", "credential", "password");
    private static final Signature LONG_GC = new Signature("JVM GC pauses",
            "A garbage-collection pause stopped the process for 500 ms or longer.", null, "gc", "heap", "memory", "jvm");

    /** Ordered: the first match wins. */
    private static final List<Signature> CAUSES = List.of(
            signature("Inode exhaustion", "Signals mention inode exhaustion rather than a full disk.",
                    "no free inodes|inodes? (?:are )?exhausted|\\bdf -i\\b.*\\b100%|\\biuse%.*\\b100%",
                    "inode", "file"),
            signature("Disk full on a node", "Signals mention a full filesystem.",
                    "no space left on device|\\benospc\\b|disk watermark.*exceeded|diskpressure\\W+true"
                            + "|low on resource: ephemeral-storage|not enough space on the disk",
                    "disk", "volume", "storage", "log"),
            signature("Redis eviction or Redis OOM", "Signals mention Redis evictions or a Redis out-of-memory condition.",
                    "oom command not allowed|evicted_keys[:=]\\s*[1-9]", "redis", "cache", "maxmemory"),
            signature("Memory leak or OOM kill", "Logs or alerts mention an out-of-memory kill or a leak.",
                    "\\boom-?kill|\\boutofmemory|\\bout of memory\\b|exit code:? 137\\b|java heap space"
                            + "|cannot allocate memory|gc overhead limit",
                    "memory", "oom", "heap", "leak"),
            signature("Postgres lock contention or deadlock", "Signals mention lock waits or a deadlock.",
                    "deadlock (?:detected|found)|lock wait timeout|due to lock timeout|could not obtain lock"
                            + "|\\b(?:waits|waiting) for \\w*lock\\b|database is locked",
                    "lock", "migration", "index", "transaction", "schema"),
            signature("Postgres replication lag", "Signals mention replica lag behind the primary.",
                    "seconds_behind_(?:master|source)\\W+[1-9]\\d+|due to conflict with recovery"
                            + "|\\b(?:replica|standby|replication)\\b.*\\b(?:lag(?:ging)?|behind|delayed)\\b(?!\\W*0\\b)",
                    "replica", "standby", "postgres", "mysql"),
            signature("Kafka broker down with under-replicated partitions",
                    "Signals mention a down broker or under-replicated partitions.",
                    "notenoughreplicas|fewer in-sync replicas|shrinking isr|leader_not_available|not_leader"
                            + "|broker may not be available|under-?replicated ?partitions\\W+[1-9]",
                    "kafka", "broker"),
            signature("Kafka consumer lag or rebalance storm", "Signals mention consumer lag or a rebalance storm.",
                    "group is rebalancing|commitfailedexception|not part of an active group|max\\.poll\\.interval"
                            + "|\\b(?:records-)?lag(?:-max)?\\b\\W+[1-9]\\d{3,}",
                    "kafka", "consumer", "partition"),
            signature("Cloud quota or limit hit", "Signals mention a cloud quota or account limit.",
                    "resource_exhausted(?!.*larger than max)|(?:vcpu|quota|instance)\\w*limitexceeded|limitexceededexception"
                            + "|\\bexceeded (?:your |the )?(?:\\w+ )?(?:quota|limit)\\b|\\bquota\\b.*\\bexceeded"
                            + "|throttlingexception|\\brate exceeded\\b",
                    "quota", "limit", "scale", "capacity"),
            signature("DNS resolution failure", "Signals mention failed name resolution.",
                    "no such host|unknownhostexception|\\benotfound\\b|\\beai_again\\b|\\bnxdomain\\b|\\bservfail\\b"
                            + "|failure in name resolution|name or service not known|could not (?:be )?resolved?\\b"
                            + "|couldn't resolve|\\blookup \\S+ on \\S+:53\\b",
                    "dns", "resolv", "domain", "hostname"),
            signature("Certificate expiry", "Signals mention an expired certificate or TLS handshake failure.",
                    "certificate (?:has |is )?expired|expired certificate|cert_has_expired|certificateexpired"
                            + "|certpathvalidatorexception: validity check failed",
                    "cert", "tls", "x509"),
            signature("Thread-pool exhaustion", "Signals mention a saturated thread pool or rejected tasks.",
                    "rejectedexecutionexception|all threads \\(\\d+\\).*\\bbusy\\b|running out of (?:\\w+ )?threads"
                            + "|thread ?pool (?:is )?(?:exhaust|starv)",
                    "thread", "executor", "worker"),
            signature("FIX session disconnect and reconnect loop", "Signals mention a FIX session reconnect loop.",
                    "msgseqnum too (?:low|high)|\\bdisconnect\\w*\\b.*\\bfix\\.\\d|\\bfix\\.\\d.*\\bdisconnect",
                    "fix", "session"),
            signature("Route or config push removed reachability",
                    "Signals mention withdrawn routes or a config push that made services unreachable.",
                    "%bgp-\\d-adjchange.*\\bdown\\b|\\bbgp\\b.*(?:hold timer expired|withdrawn|session down)",
                    "route", "bgp", "config push", "network"),
            signature("Autoscaling not keeping up", "Signals mention scale-out lagging behind load.",
                    "toomanyreplicas|\\d+/\\d+ nodes are available.*insufficient|max node group size"
                            + "|unable to compute the replica count",
                    "scal", "hpa", "replica", "node"));

    /** What a service sees when something else is wrong, so these only win when no cause is visible. */
    private static final List<Signature> SYMPTOMS = List.of(
            signature("Connection pool exhaustion", "Signals mention pool exhaustion or refused connections.",
                    "queuepool limit|too many (?:clients|connections)|connection slots are reserved|max pool size was reached"
                            + "|connection is not available, request timed out|could not get a resource (?:from|since) the pool"
                            + "|timeout waiting for connection from pool",
                    "pool", "exhaust", "redis", "connection", "maxtotal"),
            signature("CPU throttling or noisy neighbour", "Signals mention CPU throttling or contention from a neighbour.",
                    "cputhrottling|nr_throttled\\W+[1-9]|\\bcpu\\b.*throttl|throttl.*\\bcpu\\b", "cpu", "limit", "resource"),
            signature("Load balancer health-check flapping",
                    "Signals mention a load balancer health check moving in and out of healthy.",
                    "failedhealthchecks|\\bserver \\S+ is down, reason: layer", "health", "probe", "balancer"),
            signature("Dependency outage", "Signals mention upstream 5xx responses or a dependency outage.",
                    "while connecting to upstream|upstream (?:connect error|timed out)|no healthy upstream"
                            + "|circuit ?breaker.*\\bopen\\b|callnotpermittedexception",
                    "upstream", "dependency", "retry", "503", "502"));

    private CauseSignatures() {}

    static Match cause(List<String> lines) {
        int rotated = indexOf(lines, ROTATION);
        int denied = indexOf(lines, AUTH_FAILURE);
        if (rotated >= 0 && denied >= 0) {
            return new Match(ROTATION_FAILED, denied);
        }
        Match match = first(CAUSES, lines);
        if (match != null) {
            return match;
        }
        for (int i = 0; i < lines.size(); i++) {
            if (longPause(lines.get(i))) {
                return new Match(LONG_GC, i);
            }
        }
        return null;
    }

    static Match symptom(List<String> lines) {
        return first(SYMPTOMS, lines);
    }

    /** A line that reports success, such as a renewed certificate, is not evidence for a fault. */
    static boolean healthy(String line) {
        return HEALTHY.matcher(line).find() && !UNHEALTHY.matcher(line).find();
    }

    private static Match first(List<Signature> signatures, List<String> lines) {
        for (Signature signature : signatures) {
            int line = indexOf(lines, signature.pattern());
            if (line >= 0) {
                return new Match(signature, line);
            }
        }
        return null;
    }

    private static int indexOf(List<String> lines, Pattern pattern) {
        for (int i = 0; i < lines.size(); i++) {
            if (pattern.matcher(lines.get(i)).find()) {
                return i;
            }
        }
        return -1;
    }

    private static boolean longPause(String line) {
        if (!GC_LINE.matcher(line).find()) {
            return false;
        }
        Matcher matcher = DURATION.matcher(line);
        while (matcher.find()) {
            double value = Double.parseDouble(matcher.group(1));
            if ((matcher.group(2).equalsIgnoreCase("ms") ? value : value * 1000) >= LONG_PAUSE_MS) {
                return true;
            }
        }
        return false;
    }

    private static Signature signature(String title, String rationale, String regex, String... changeWords) {
        return new Signature(title, rationale, Pattern.compile(regex, Pattern.CASE_INSENSITIVE), changeWords);
    }

    record Signature(String title, String rationale, Pattern pattern, String... changeWords) {
        /** Whether a change summary talks about the same area as this cause. */
        boolean relatesTo(String changeSummary) {
            String summary = changeSummary == null ? "" : changeSummary.toLowerCase(Locale.ROOT);
            for (String word : changeWords) {
                if (summary.contains(word)) {
                    return true;
                }
            }
            return false;
        }
    }

    record Match(Signature signature, int line) {}
}
