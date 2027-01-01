package io.oncalllens.e2e;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;

final class ScenarioClock {
    static final String TRACE_ID = "4bf92f3577b34da6a3ce929d0e0e4736";
    static final String INCIDENT_ID = "PINC4821";
    static final String SERVICE = "checkout-api";
    static final String CHANNEL = "inc-4821";

    final Instant now;
    final Instant deployAt;
    final Instant spikeAt;
    final Instant alertAt;
    final Instant errorAt;
    final Instant ticketAt;
    final Instant slackAt;

    ScenarioClock(Instant now) {
        // OpenSearch date_histogram buckets start on the minute. Truncating keeps
        // those bucket timestamps on the same side of the Opsgenie alert every run.
        this.now = now.truncatedTo(ChronoUnit.MINUTES);
        this.deployAt = this.now.minusSeconds(50 * 60);
        this.spikeAt = this.now.minusSeconds(40 * 60);
        this.alertAt = this.now.minusSeconds(38 * 60);
        this.errorAt = this.now.minusSeconds(35 * 60);
        this.ticketAt = this.now.minusSeconds(30 * 60);
        this.slackAt = this.now.minusSeconds(28 * 60);
    }

    String iso(Instant instant) {
        return DateTimeFormatter.ISO_INSTANT.format(instant);
    }

    String snow(Instant instant) {
        return DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneOffset.UTC).format(instant);
    }

    String slackTs(Instant instant) {
        return instant.getEpochSecond() + ".000100";
    }

    long epoch(Instant instant) {
        return instant.getEpochSecond();
    }
}
