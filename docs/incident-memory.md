# Incident memory

Resolved incidents can be indexed with `index_incident`. The record stores the service, symptoms, error signature, change type, resolution, report text, and team ACL.

`find_similar_incidents` scores candidates with structured overlap plus knowledge-base vector search. Feedback from `rate_incident_suggestion` (`helpful` or `wrong`) moves later ranking.

Incident reports include a “similar past incidents and what fixed them” section.

## Guards

- Chinese and Japanese symptom words are expanded to the English terms used in stored incidents (`连接池` / `プール` → pool, `证书` / `証明書` → certificate).
- A similar symptom with a different error signature is returned with a caution and a lower score. The old fix is not treated as confirmed.
- A resolution marked reverted or later undone is labelled as a stale fix.
- A second index of the same service and resolution is treated as a duplicate postmortem.
- `memory.retentionDays` purges older records. Deleting an incident removes it from later matches.
- Team ACLs hide incidents the caller cannot see.
