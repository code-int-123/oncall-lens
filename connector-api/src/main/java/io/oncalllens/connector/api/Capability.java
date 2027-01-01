package io.oncalllens.connector.api;

/**
 * Data kinds and write actions a connector may declare.
 * New constants may be added in a minor API release. Removing or renaming a constant is a major change.
 */
public enum Capability {
    ALERTS,
    INCIDENTS,
    TICKETS,
    ERRORS,
    LOGS,
    METRICS,
    CHANGES,
    TRACES,
    CMDB,
    CHAT,
    KNOWLEDGE,
    WRITE_ACK,
    WRITE_NOTE,
    WRITE_COMMENT,
    WRITE_PUBLISH
}
