# Writing a connector

oncall-lens loads connectors in four ways:

1. Built-in connectors compiled into the server. They implement the same SPI as plugins.
2. Java plugins discovered with `ServiceLoader`, from the classpath or from a `plugins/` directory.
3. Declarative YAML HTTP connectors for simple REST sources.
4. An optional MCP proxy that mounts another MCP server's tools and resources.

The stable contract is documented in [connector-api.md](connector-api.md).

## Java plugin

1. Depend on `io.oncalllens:oncall-lens-connector-api` with `provided` scope. Install that module locally from this repository; it is not published to Maven Central.
2. Implement `ConnectorProvider` and one or more `Connector` classes.
3. Declare the provider in `META-INF/services/io.oncalllens.connector.api.ConnectorProvider`.
4. Package a jar and copy it into the plugins directory.

```bash
mvn -f connector-api/pom.xml install
mvn -f examples/sample-connector/pom.xml package
mkdir -p plugins
cp examples/sample-connector/target/sample-connector.jar plugins/
export ONCALL_LENS_PLUGINS_DIR="$PWD/plugins"
java -jar target/oncall-lens.jar --demo --config config/oncall-lens.demo.yaml
```

`list_connectors` reports loaded plugins, their checksums, and health. Startup logs print the same list.

Each plugin jar gets its own classloader. The loader is child-first for plugin classes and parent-first for `io.oncalllens.connector.api`. A plugin cannot see server internals through its classloader. It still runs in the same JVM, so only install trusted jars.

### Config and pins

```yaml
plugins:
  directory: plugins
  requirePins: false
  pins:
    sample-connector.jar: "sha256:<hex>"
  config:
    sample:
      service: checkout-api
```

`ONCALL_LENS_PLUGINS_DIR` overrides `plugins.directory`. If a pin is present and the SHA-256 does not match, startup fails. If `requirePins` is true, every jar must be pinned.

### Archetype

```bash
mvn -f connector-api/pom.xml install
mvn -f oncall-lens-connector-archetype/pom.xml install
mvn archetype:generate \
  -DarchetypeGroupId=io.oncalllens \
  -DarchetypeArtifactId=oncall-lens-connector-archetype \
  -DarchetypeVersion=0.4.0 \
  -DgroupId=com.example \
  -DartifactId=acme-connector \
  -DconnectorId=acme
```

### Contract tests

`oncall-lens-connector-testkit` provides `ConnectorContract`, a WireMock harness, and an optional Testcontainers harness. Extend `ConnectorContract` and return your connector. The sample project does this in `SampleConnectorContractTest`.

## YAML HTTP connector

Use YAML when the source is a simple REST API and JSONPath can map fields onto the shared model.

```yaml
httpConnectors:
  - id: statuspage
    displayName: LumenCart status page
    baseUrl: https://status.example.test
    auth:
      type: none
    endpoints:
      alerts:
        path: /api/v2/incidents.json
        items: $.incidents
        fields:
          id: $.id
          title: $.name
          service: $.components[0].name
          severity: $.impact
          status: $.status
          startedAt: $.created_at
          url: $.shortlink
    pagination:
      style: none
```

Supported auth types: `none`, `bearer`, `basic`, and `header`.

Supported pagination styles: `none`, `page`, `offset`, and `cursor`.

JSONPath support is the subset `$`, `$.field`, `$.items[0]`, `$.items[*]`, and `$.items[*].id`.

Two invented examples live in the repository:

- `config/examples/status-page.yaml`
- `config/examples/freshdesk-tickets.yaml`

Endpoint names select the data kind: `alerts`, `incidents`, `incident`, `tickets`, `errors`, `logs`, `metrics`, `changes`, `traces`, `chat`, and `knowledge`.

## MCP proxy

```yaml
mcpProxies:
  - id: remote-lens
    displayName: Remote oncall-lens
    url: http://127.0.0.1:8080
    # or:
    # command: java
    # args: ["-jar", "/opt/other-oncall-lens.jar", "--demo"]
```

The proxy initializes the remote server, lists tools, and maps known read tools onto the connector SPI. Remote resources become knowledge-base documents. The proxy does not forward write tools.

## Trust model

- Plugins, YAML connectors, and MCP proxies are invoked only through the host registry and MCP tools.
- PII redaction runs on tool output. Guarded connectors also redact plugin text fields.
- Knowledge-base documents keep `allowedTeams`, and team ACL is enforced on search for non-local principals.
- Every tool call is audited when audit is enabled.
- Write tools stay unregistered unless writes are enabled. When approvals are required, the first call is a preview. Plugin write methods also require the host write gate.
- A plugin cannot turn those checks off. It can still do anything the JVM process can do, because it runs in-process. Treat plugin jars as trusted code.
- Pin checksums when you need to detect a replaced jar.

## Build order

```bash
mvn -f connector-api/pom.xml install
mvn -f connector-testkit/pom.xml install
mvn -DskipTests package
```
