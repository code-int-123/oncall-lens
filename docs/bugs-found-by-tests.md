## Bugs found by tests

| Scenario | Symptom | Fix | Commit |
| --- | --- | --- | --- |
| Wrong OIDC issuer | HTTP MCP returned 500 when JWKS discovery used the rejected issuer | Check issuer, audience, and expiry before key lookup; map auth failures to 401 | `d70cdbe` |
| Duplicate PagerDuty and Opsgenie alerts | The same page appeared twice in `list_active_alerts` and the report | Merge pagerduty/opsgenie alerts with the same service and title within 15 minutes | `d70cdbe` |
| ServiceNow incident with the same title | Dedup also merged ServiceNow with PagerDuty | Restrict merge to pagerduty and opsgenie | `d70cdbe` |
| Overlapping incidents | Correlation fetched chat from a guessed channel when none was supplied | Fetch chat only when the caller provides a channel | `d70cdbe` |
| Incident with no root cause | The report named a weak or KB-only hypothesis | Return suspected cause `unknown` when evidence is missing or confidence is below 0.35 | `d70cdbe` |
| Partial connector outage | Failed sources were omitted from the report | Record `missing:` sources and `Missing source:` open questions | `d70cdbe` |
| Offset timestamps and DST | `2026-03-08T03:30:00-04:00` failed `Instant.parse` | Accept offset, zone, local, and epoch timestamps | `d70cdbe` |
| Clock skew | Alerts a few seconds in the future were dropped | Allow 300 seconds of future skew | `d70cdbe` |
| Prometheus NaN/Inf | Non-finite samples poisoned anomaly detection and Grafana snapshots | Skip non-finite samples | `d70cdbe` |
| 10k alert volume | PagerDuty and Opsgenie stopped after 500 alerts | Raise the page cap and apply the caller limit after dedup | `d70cdbe` |
| Slow sources | HTTP timeout was fixed at 30s | Honour `ONCALL_LENS_HTTP_TIMEOUT_SECONDS` | `d70cdbe` |
| Plugin huge payload or hang | A plugin could stall the tool call or return an unbounded list | Time out plugin calls and cap lists and text | `d70cdbe` |
| Unusual PII | Obfuscated email and SSN values were left in tool output | Redact those formats | `d70cdbe` |
| Postgres restart mid-run | KB search and audit writes failed on a closed JDBC connection | Reconnect and retry once | `d70cdbe` |
| Golden incident lookup | Opsgenie 404 for a PagerDuty id marked Opsgenie missing and dumped the WireMock body | Treat 404 as not found and collapse vendor error bodies | `d70cdbe` |
| Mustache raw tag | `{{{raw}}}` was escaped | Render triple-brace tags before double-brace tags | `d70cdbe` |
| Empty knowledge-base registry | Search auto-ingest threw when the registry was null | Skip connector fetch when no registry is attached | `d70cdbe` |
| Template path traversal | Already rejected; scenario test locks the behaviour | `ReportRenderer` rejects `..` and path separators | `d70cdbe` |
| Golden incident report | Trace duration jumped to about 36 minutes, or the trace disappeared from the report | Seed the checkout trace once, poll Tempo blocks every second, and merge an unbounded Tempo search with the windowed search | `d70cdbe` |
| Golden timeline order | Tied metric peaks picked whichever sample arrived last, so anomaly time and report order changed between runs | Keep the earliest sample when peak deviation ties, and break timeline timestamp ties by kind, source, and ref | `d70cdbe` |
| Timeline timestamp order | `Instant.toString()` drops trailing zeros, so a whole-second event sorted after a later event in the same second | Sort timeline rows by instant and render fixed-width nanosecond timestamps | `d70cdbe` |
| Golden anomaly order | OpenSearch minute buckets landed before or after the Opsgenie alert depending on the wall-clock second | Align the scenario clock to the minute so histogram buckets stay ordered | `d70cdbe` |
| Repeated vendor page | A PagerDuty, Slack, or connector-api cursor that repeated kept paging | Stop when a page adds no new ids or the cursor repeats | `b25862d` |
| Gzip vendor response | A gzip body was parsed as JSON and the alert list failed | Decode `Content-Encoding: gzip` before parsing | `b25862d` |
| Rate-limit reset header | A 429 with only `X-RateLimit-Reset` retried immediately | Wait for the reset header, capped at 5 seconds | `b25862d` |
| Jira custom title and comments | A custom field title was dropped, and comments used the unpublished v2 string body | Fall back to `customfield_*` and post the v3 document, with a v2 fallback | `b25862d` |
| ServiceNow renamed title | `u_short_description` left the incident title empty | Fall back from `short_description` to `u_short_description` and `description` | `b25862d` |
| Kubernetes partial denial | A 403 on events, replicasets, or pods hid deployment changes | Catch each resource failure and still return the readable changes | `b25862d` |
| Large alert window | Hundreds of alerts produced an unbounded timeline | Keep the first 500 events and add a truncation summary | `b25862d` |
| Malformed stdio JSON-RPC | One non-JSON line stopped the stdio session from answering the next call | Drop lines that are not JSON before the MCP transport reads them | `b25862d` |
| Phone redaction of UUIDs | HTTP PII redaction rewrote a pending-action UUID, so approval returned unknown action | Leave UUID tokens unchanged while still redacting phone numbers | `b25862d` |
| Proxy, custom CA, and HTTP port | Connector calls ignored `HTTP_PROXY`/`NO_PROXY` and a custom CA bundle, and the HTTP e2e helper did not set the listen port | Honour proxy env and system properties, merge `ONCALL_LENS_CA_BUNDLE`, and pass `ONCALL_LENS_HTTP_PORT` | `b25862d` |
| Coincidental deploy ranked as the cause | A nearby deploy outranked pool, certificate, and upstream evidence | Boost a change only when its summary names the same cause family, and prefer the change that does | `863d0ab` |
| Cascade alerts dropped from the report | Correlating one service hid upstream alerts on dependent services, so blast radius stayed local | Keep other-service alerts when titles overlap the incident or the signals name an upstream fault | `863d0ab` |
| Reopened PagerDuty incidents omitted | `list_active_alerts` requested only triggered and acknowledged incidents | Also request `reopened` | `863d0ab` |
| Offset timestamps without a colon | Jira times such as `+0800` parsed as null | Insert the colon before `OffsetDateTime` parsing | `863d0ab` |
| Approved audit deletion failed | Approving `forget_user_data` or `purge_expired_audit` returned unknown write tool | Execute those approved writes against the audit log | `863d0ab` |
| Repeat-call hint on a second read | A legitimate second identical report call appended a loop warning and changed the golden report | Emit the hint from the third identical call within 5 seconds | `863d0ab` |
| Overlapping incidents shared generic tokens | Titles that only shared `unique` and `token` were treated as the same incident | Ignore those generic tokens when linking related alerts | `863d0ab` |
| Golden report depended on the checkout path | The snapshot stored absolute knowledge-base paths and exact similarity scores, so CI failed on a different runner directory | Relativise repository paths, replace scores with a placeholder, and sort the sources list | `144c7d5` |
| Generated report left contact details visible | A stdio incident report kept an email and a phone number in the timeline and actions taken | Redact those contact details in generated reports by default, and keep the explicit PII off switch | `144c7d5` |
| Webhook storm started one investigation per delivery | Hundreds of alerts for one incident each used the delivery id as the investigation key | Coalesce on the incident id and start another investigation only after a resolve and a new trigger | `647e3c7` |
| Past topology query recursed into refresh | An empty past snapshot called refresh, which called snapshot again | Refresh only a current empty snapshot | `647e3c7` |
| ConfigLoader service-team maps did not compile | YAML `serviceTeams` used `LinkedHashMap` without an import | Import `LinkedHashMap` | `647e3c7` |
| Blast radius listed dependencies instead of dependents | A shared database outage omitted the services that call it | Return the failed service plus transitive callers | `647e3c7` |
| Similar incidents ignored the stored resolution | Indexing a prior id with no live incident stored only the id, so DNS and quota queries returned earlier same-service incidents | Keep the resolution in the indexed title and symptoms, and rank overlap against that text | `647e3c7` |
| Parallel tests shared one knowledge-base file | A relative `kb.store` path ignored `dataDir`, so concurrent tests wrote the same SQLite metadata and failed the primary key | Resolve a relative store path under `dataDir`, and replace index metadata instead of inserting a duplicate key | `647e3c7` |
| Webhook storm started a second investigation | Alerts that arrived while the first investigation was running were treated as a retrigger and started a follow-up | Keep same-firing deliveries on the in-flight investigation, and start another investigation only after a resolve and a new trigger | `647e3c7` |
| Config restart log missed under parallel e2e | `configChangesRequireARestart` slept two seconds and then read stderr, so a slow JVM start under the full suite missed the restart line | Wait up to 30 seconds for the restart log before stopping the process | `647e3c7` |
| Parallel e2e wrote Surefire cases into the wrong class file | A finished test landed in another class XML, so one suite reported zero tests | Regroup Surefire XML by the testcase classname before the report and the CI upload | `647e3c7` |
| Downstream dependency alert dropped | Correlating checkout-api ignored a Redis alert whose title did not name checkout-api | Include alerts on services the investigated service calls | `2d59576` |
| Same-provider alert storm stayed duplicated | Two PagerDuty copies of the same firing alert both survived dedup | Collapse the same provider, service, and title within 15 minutes | `2d59576` |
| Past clock skew dropped an alert | An alert two minutes before the window start was excluded, while future skew was already allowed | Allow 300 seconds of past skew as well | `2d59576` |
| Europe/London local timestamp failed | `2026-03-29T02:30:00 Europe/London` did not parse | Parse a trailing zone id and a bracketed zone | `2d59576` |
| Report PII missed finance identifiers | UK NI numbers, IBANs, and sort codes stayed visible, and any 13-19 digit string was treated as a card | Redact those identifiers and require a Luhn check before redacting a card | `2d59576` |
| Finance phrases were not named | Market-data feed gap, settlement file late, batch overrun, bad reference-data load, and payment-gateway certificate expiry ranked as generic signals | Add named signals for those phrases | `2d59576` |
| Expired PagerDuty OAuth token stopped the read | A 401 during alert listing failed the investigation even though a refresh token was configured | Force an OAuth refresh and retry the PagerDuty read once | `2d59576` |
| Huge log line entered the correlation unchanged | A 20k character log message was kept in full | Clip correlated log messages at 8,000 characters | `2d59576` |
| Console investigation visible across teams | Opening an investigation returned evidence before the team ACL was checked | Resolve the investigation service and reject callers outside that team | `7050236` |
| Settlement file and bad load ranked as nearby phrases | A late settlement file was named as a failed settlement job, and a bad reference-data load was named as a late feed | Give those phrases their own named causes and check the more specific phrase first | `7050236` |
| Root-cause ranking ignored logs, chat, and tickets | A cause that appeared only in a log or chat line stayed unnamed | Include log, chat, and ticket text in the signal blob | `7050236` |
| Huge alert listing timed out under the full suite | Paging 10,000 alerts took about 110 seconds and the MCP client stopped at 60 seconds | Allow 180 seconds for that listing call | `7050236` |
| Opsgenie close webhook ignored | Every action reused the alert id as the delivery id, so `Close` was dropped as a duplicate, and `Close` was not read as resolved | Include the action and `updatedAt` in the delivery id, time later actions by `updatedAt`, and treat close as resolved | `70ab4d3` |
| Alertmanager and Grafana refire ignored | A second firing after a resolve reused the delivery id, and the resolve was timed at `startsAt` | Include `startsAt` in the delivery id and time a resolve at `endsAt` | `70ab4d3` |
| Datadog recovery not linked | The event id was used as the incident id, and `Recovered` was not read as resolved | Prefer `alert_id`, then `aggreg_key`, and treat recovered as resolved | `70ab4d3` |
| Webhook secret rotation | Only the first of several comma-separated signatures was checked | Accept the delivery when any signature matches | `70ab4d3` |
| Investigation JSON with a line break | Control characters and bracketed plain text produced invalid JSON | Encode strings with the JSON mapper and embed only text that parses | `70ab4d3` |
| Secrets left in JSON and Basic headers | A quoted JSON password, `Authorization: Basic` credentials, and a secret that extends a shorter one stayed visible | Redact quoted JSON pairs and authorization schemes, and replace the longest known secret first | `70ab4d3` |
| Different non-Latin alerts merged | Titles in Chinese and other scripts normalised to an empty string, so unrelated alerts collapsed | Keep letters and digits from every script in the fingerprint | `70ab4d3` |
| Flat zero metric flagged | A series that stayed at zero was always reported as an anomaly | Skip the drop ratio when the baseline is zero | `70ab4d3` |
| Slack rejection reported as posted | HTTP 200 with `ok:false` counted as posted, and a Slack failure stopped the Teams post | Treat `ok:false` as a failure and deliver to each destination separately | `70ab4d3` |
| Ingress lost backends | Only one backend of a shared ingress stayed in the topology | Keep every backend from the latest observation | `70ab4d3` |
| Webhook-resolved incidents not remembered | The shared automatic resolution text made each later incident on a service a duplicate of the first | Do not deduplicate on automatic resolution text | `70ab4d3` |
| Custom template crash | A section tag with inner spaces or without a close tag threw `IndexOutOfBoundsException` | Match section tags with optional spaces and run an unclosed section to the end | `70ab4d3` |
| Postmortem timeline order | A whole-second event sorted after a later event in the same second | Sort postmortem rows by instant | `70ab4d3` |
| Vendor error messages not recognised | `no such host`, long GC pauses, Kafka rebalances, lock timeouts, and quota errors were `unknown` or named as another cause | Match the messages that vendors print, one line at a time, with causes before symptoms | `cda9405` |
| Normal log lines reported as faults | `1502ms` matched `502`, `room` matched `oom`, and a renewed certificate matched certificate expiry | Match whole words and ignore lines that only report success | `cda9405` |
| Evidence cited an unrelated line | The top hypothesis cited the first log line even when another line named the cause | Cite the matching line first | `cda9405` |
| Alert storm timed out the report | Dedup compared every pair of alerts and recomputed both fingerprints each time, so a 10,000-alert report could pass the 60 second client limit | Look up duplicates by fingerprint and compute each one once | `7330c4c` |
