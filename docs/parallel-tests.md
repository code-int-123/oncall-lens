# Parallel tests

Unit tests run with JUnit 5 parallel execution across classes and two Surefire forks. Methods in a class stay on one thread. Classes that mutate process-wide state are `@Isolated`: `ConfigEnvCoverageTest`, `Scenario2RegressionTest`, `PostgresVectorStoreTest`, and `V050StdioStartupTest`. A relative knowledge-base store path resolves under `dataDir`, so each test data directory keeps its own SQLite file.

End-to-end classes run concurrently, three at a time. Classes that share the Testcontainers stack hold `@ResourceLock("e2e-stack")`. Each scenario class uses its own data directory, WireMock container, and free HTTP port. The e2e suite stays on one Surefire fork so the shared stack is started once.

CI sets `rerunFailingTestsCount=2`. Reruns are printed by `scripts/report-flakes.py` and are not treated as clean passes. After the e2e suite, `scripts/regroup-junit.py` rewrites Surefire XML so each file holds the cases for that class. The e2e workflow shards by tag and merges the JUnit XML with `scripts/merge-junit.py`. Each shard also uploads its JaCoCo exec from the instrumented server JVMs, and the merge job records those files. Group runs keep nightly tests excluded.

On this machine the unit suite took 33s with one Surefire fork and JUnit parallel execution off, and 22s with two forks and JUnit parallel execution on. Both runs used JaCoCo and 203 tests.

Local Testcontainers reuse is optional:

```bash
export E2E_REUSE=1
mkdir -p ~/.testcontainers
grep -q testcontainers.reuse.enable ~/.testcontainers.properties 2>/dev/null \
  || echo 'testcontainers.reuse.enable=true' >> ~/.testcontainers.properties
```
