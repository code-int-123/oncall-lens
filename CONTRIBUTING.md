# Contributing to opsbridge-mcp

Thanks for helping improve this self-hosted MCP server. The core is Apache-2.0 and fully usable without a licence key.

## Development setup

- Java 21
- Maven 3.8+
- Optional: Docker, for image builds

```bash
mvn test
mvn -DskipTests package
java -jar target/opsbridge-mcp.jar --demo
```

Tests use recorded or mocked vendor API responses. Do not add tests that require real credentials.

## Adding a connector

1. Create a class that implements `io.opsbridge.connector.OpsConnector`.
2. Enable it only when the required API token or OAuth credentials are present.
3. Call official HTTP APIs. Do not scrape websites or automate username/password browser login.
4. Map vendor payloads onto the normalised records in `io.opsbridge.model.Models`.
5. Register the connector in `ConnectorRegistry`.
6. Add fixture JSON under `src/test/resources/fixtures/` and a unit test that uses `FixtureTransport`.
7. Document the required environment variables in the README.

Keep write operations behind `writesEnabled`. Read tools must stay usable without that flag.

## Knowledge base and analysis

- Prefer small, source-cited changes to `suggest_root_causes`.
- Never raise confidence to 1.0 or describe a hypothesis as confirmed.
- Sample docs must stay generic and invented.

## Security

- Load secrets from environment variables or a local config file that is not committed.
- Do not log raw tokens. Use `SecretRedactor`.
- Do not add telemetry.

## Pull requests

- Keep changes focused.
- Run `mvn test` before opening a PR.
- Describe connector behaviour, config, and any new tools.
