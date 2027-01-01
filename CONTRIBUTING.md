# Contributing to oncall-lens

Thanks for helping improve this self-hosted MCP server. The core is Apache-2.0 and fully usable without a licence key.

## Development setup

- Java 21
- Maven 3.8+
- Optional: Docker, for image builds
- Optional: Postgres, to exercise `kb.storage=postgres`

```bash
./scripts/install-modules.sh
mvn test
mvn -DskipTests package
java -jar target/oncall-lens.jar --demo
```

`connector-api` and `connector-testkit` are not on Maven Central. `scripts/install-modules.sh` installs them and builds the sample connector jar.

To run the Postgres store test locally:

```bash
docker compose --profile postgres up -d postgres
ONCALL_LENS_TEST_POSTGRES_URL=jdbc:postgresql://localhost:5432/oncalllens \
ONCALL_LENS_TEST_POSTGRES_USER=oncalllens \
ONCALL_LENS_TEST_POSTGRES_PASSWORD=oncalllens \
./scripts/install-modules.sh && mvn test
```

Tests use recorded or mocked vendor API responses. Do not add tests that require real credentials.

## Adding a connector

1. Create a class that implements `io.oncalllens.connector.OpsConnector`.
2. Enable it only when the required API token or official API credentials are present.
3. Call official HTTP APIs. Do not scrape websites or automate username/password browser login.
4. Map vendor payloads onto the normalised records in `io.oncalllens.model.Models`.
5. Register the connector in `ConnectorRegistry`.
6. Add fixture JSON under `src/test/resources/fixtures/` and a unit test that uses `FixtureTransport`.
7. Document the required environment variables in the README.

Keep write operations behind `writesEnabled`. Read tools must stay usable without that flag.

## Knowledge base and analysis

- Prefer small, source-cited changes to `suggest_root_causes`.
- Never raise confidence to 1.0 or describe a hypothesis as confirmed.
- Sample docs must stay generic and invented.
- SQLite is the default store. Postgres support must keep the same chunk schema and ranking behaviour.
- Incident reports keep the structured model separate from rendering. New output formats belong in the templates directory, not in assembler code.
- Missing report fields must stay `unknown`. Do not invent resolution times, impact, or a confirmed root cause.

## Security

- Load secrets from environment variables or a local config file that is not committed.
- Do not log raw tokens. Use `SecretRedactor`.
- Do not add telemetry.

## Pull requests

- Keep changes focused.
- Run `./scripts/install-modules.sh` and `mvn test` before opening a PR.
- Describe connector behaviour, config, and any new tools.
- CI installs the connector modules, runs `mvn test`, and publishes a JaCoCo report artifact.
