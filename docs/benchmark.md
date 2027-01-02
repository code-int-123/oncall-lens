# Public RCA benchmark

This benchmark is an open, invented set of incidents. It reuses the scenario5 and scenario6 phrases and adds a few extra invented cases. No production data is included.

## Cases

`benchmark/cases.json` lists each case id, service, alert title, optional log, change, ticket, and chat evidence, and the needle that a named cause should contain. The phrases reuse the scenario5 and scenario6 incidents. Several cases put the cause in a log or chat line rather than the alert title. One case, `B-UNKNOWN`, has no matching operational phrase and should stay `unknown`.

## Deterministic oncall-lens run

```bash
./scripts/install-modules.sh
mvn -DskipTests package
./scripts/benchmark.sh
```

The script runs:

```bash
java -jar target/oncall-lens.jar --benchmark --benchmark-cases benchmark/cases.json --demo
```

That path uses the same deterministic ranker as `suggest_root_causes`. It reads the invented alert, log, change, ticket, and chat evidence. It does not call an LLM. Results go to `benchmark/results.json`.

A case counts as named when the top hypothesis title or rationale contains the needle. The unknown case counts only when the top hypothesis is `unknown`.

## Realistic log cases

The cases above describe each fault in nearly the same words as the rules, so a full score there shows only that the rules still work. Two further sets use the messages that runtimes, databases, brokers, and clouds print, such as `no such host` or `canceling statement due to lock timeout`. They also include normal lines that must stay `unknown`, such as `GET /v1/items 200 1502ms`.

- `benchmark/realistic-dev.json` is used to write and tune rules.
- `benchmark/realistic-holdout.json` is only for checking. Do not change a rule to fix a holdout miss. Collect new cases first, then move the old ones to the development set.

These cases are scored strictly: the title of the top hypothesis must equal `cause`. A match in the rationale does not count.

| Set | Before the signature rules | After |
| --- | ---: | ---: |
| Development, faults | 14 of 43 | 43 of 43 |
| Development, normal lines | 1 of 8 | 8 of 8 |
| Holdout, faults | 16 of 39 | 39 of 39 |
| Holdout, normal lines | 1 of 10 | 8 of 10 |

The holdout was written and frozen before the rules were changed, and the score is from its first run. The two misses are `consumer lag 0 on all partitions` and `disk usage 41%, inode usage 12%`, which are still reported as faults.

Read these numbers with care. The same author wrote both sets and the rules, most cases have one to three log lines, and no production logs are included. Accuracy on real incidents is likely to be lower.

## HolmesGPT

HolmesGPT is scored only when a CLI or container and a live LLM key are available. This repository does not invent HolmesGPT numbers.

To run HolmesGPT yourself with the same cases:

1. Install the HolmesGPT CLI, or set `HOLMES_IMAGE` to a HolmesGPT container image.
2. Export the same LLM settings you use for oncall-lens, for example `OPENAI_API_KEY` or `XAI_API_KEY`, and the model name.
3. Set `HOLMES_MODEL` or `ONCALL_LENS_LLM_MODEL` to the same model name used for oncall-lens.
4. Run `./scripts/benchmark.sh`. When `holmes` is on `PATH`, the script runs `holmes ask "<case evidence>" --model "$HOLMES_MODEL" --no-interactive` for each case. When `HOLMES_IMAGE` is set, it runs `docker run --rm -e OPENAI_API_KEY -e XAI_API_KEY -e HOLMES_API_KEY "$HOLMES_IMAGE" ask ...` with the same prompt and model.
5. Record the HolmesGPT answer in the table below. Leave a cell `pending` until that run finishes.

For the realistic sets, pass the case file and both output files: `./scripts/benchmark.sh benchmark/realistic-holdout.json benchmark/realistic-holdout-results.json benchmark/holmes-realistic-holdout.json`. HolmesGPT answers are free text and are scored on the `needle` keyword, while oncall-lens is scored on the exact title, so compare the answers by hand before publishing a result.

If the CLI, container, or key is missing, `scripts/benchmark.sh` writes `benchmark/holmes-results.json` with `"holmesGpt": "pending"`.

## Results

Deterministic oncall-lens run on 2027-01-02. HolmesGPT columns are pending because this environment had no HolmesGPT CLI or container and no live LLM key.

Named the expected cause in 34 of 34 cases. Most cases hide the cause in a log, chat line, or ticket rather than the alert title.

| Case | Title | oncall-lens | Named | HolmesGPT |
| --- | --- | --- | --- | --- |
| `B-UNKNOWN` | unexplained blip with no matching phrase | unknown | yes | pending |
| `B-POOL` | checkout-api latency after a deploy | Connection pool exhaustion | yes | pending |
| `B-CERT` | payments-api errors | Certificate expiry | yes | pending |
| `B-KAFKA` | orders-api lag | Kafka consumer lag or rebalance storm | yes | pending |
| `B-BROKER` | orders-api produce failures | Kafka broker down with under-replicated partitions | yes | pending |
| `B-LOCK` | ledger-api timeouts | Postgres lock contention or deadlock | yes | pending |
| `B-REPL` | ledger-api stale reads | Postgres replication lag | yes | pending |
| `B-REDIS` | checkout-api cache misses | Redis eviction or Redis OOM | yes | pending |
| `B-DISK` | catalog-api write errors | Disk full on a node | yes | pending |
| `B-INODE` | catalog-api cannot create files | Inode exhaustion | yes | pending |
| `B-DNS` | checkout-api dependency errors | DNS resolution failure | yes | pending |
| `B-LB` | edge-api intermittent 502 | Load balancer health-check flapping | yes | pending |
| `B-CRON` | batch-api CPU spike | Noisy cron or batch job | yes | pending |
| `B-THREAD` | checkout-api rejected requests | Thread-pool exhaustion | yes | pending |
| `B-GC` | checkout-api latency spike | JVM GC pauses | yes | pending |
| `B-ROT` | payments-api auth failures | Certificate or secret rotation gone wrong | yes | pending |
| `B-QUOTA` | edge-api create failures | Cloud quota or limit hit | yes | pending |
| `B-HPA` | checkout-api saturation | Autoscaling not keeping up | yes | pending |
| `B-CDN` | edge-api stale assets | CDN or edge misconfiguration | yes | pending |
| `B-OPEN` | trading-api latency | Market-open traffic spike | yes | pending |
| `B-EOD` | settlement-api late | Delayed end-of-day batch missing its cut-off | yes | pending |
| `B-REF` | pricing-api bad prices | Reference-data feed late or corrupted | yes | pending |
| `B-FIX` | trading-api session errors | FIX session disconnect and reconnect loop | yes | pending |
| `B-SET` | settlement-api job failed | Settlement job failed on a bad record | yes | pending |
| `B-MDGAP` | trading-api quotes missing | Market-data feed gap | yes | pending |
| `B-SETFILE` | settlement-api file missing | Settlement file late | yes | pending |
| `B-EODRUN` | settlement-api still running | End-of-day batch overrun | yes | pending |
| `B-CERTGW` | payments-api gateway errors | Certificate expiry on a payment gateway | yes | pending |
| `B-REFLOAD` | pricing-api downstream errors | Reference-data bad load | yes | pending |
| `B-OOM` | checkout-api restarts | Memory leak or OOM kill | yes | pending |
| `B-5XX` | checkout-api errors | Dependency outage | yes | pending |
| `B-WAF` | edge-api CPU spike | Bad WAF or regex rule | yes | pending |
| `B-CHAT` | checkout-api pages | Connection pool exhaustion | yes | pending |
| `B-TITLE` | checkout-api Redis pool exhausted after deploy | Connection pool exhaustion | yes | pending |
