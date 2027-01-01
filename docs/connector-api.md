# Connector API

`oncall-lens-connector-api` is the stable SPI third-party connectors compile against. The module depends only on the JDK.

## Version

The connector API version is independent of the oncall-lens application version.

| API | Meaning |
| --- | --- |
| `1.0.0` | First stable connector SPI, shipped with oncall-lens 0.4.0 |

`ConnectorApi.VERSION` is the host API version. A plugin reports the version it was compiled against from `ConnectorProvider.apiVersion()`.

## Compatibility

The host uses semantic versioning for this module:

- **Major** (`2.0.0`): incompatible. The host refuses to load a provider whose major version differs from `ConnectorApi.MAJOR`. No plugin code from that provider is invoked.
- **Minor** (`1.1.0`): compatible additions. New default methods, new capability constants, and new optional model fields may appear. A plugin compiled against `1.0.0` continues to load on a `1.x` host.
- **Patch** (`1.0.1`): compatible fixes. Behaviour of existing methods stays the same.

A plugin compiled against a newer minor version of the same major line may call methods the older host does not have. Build plugins against the API version of the oldest host you intend to support.

`ConnectorApi.requireCompatible(providerId, providerVersion)` performs the check. Incompatible providers are listed as `rejected` and are not registered.

## Stability guarantee

Within API major version 1, the following stay binary compatible:

- SPI interfaces in `io.oncalllens.connector.api` and `io.oncalllens.connector.api.spi`
- Model records in `io.oncalllens.connector.api.model`
- `ConnectorProvider`, `ConnectorContext`, `ConnectorDescriptor`, `ConfigSchema`, `Health`, `Page`, `Pages`, and `RateLimiter`

The host may add default methods. Removing a method, changing a record component, or changing checked failure behaviour is a major release.

Application classes outside `io.oncalllens.connector.api` are not part of this guarantee. Plugins must not depend on them. Each plugin jar is loaded with an isolated classloader whose parent exposes only the JDK and the connector API.

## What the SPI covers

Each data kind has its own interface:

- alerts and incidents
- errors
- tickets
- chat
- knowledge-base documents
- metrics snapshots
- logs
- traces
- changes

`Connector` extends those interfaces and adds identity, capabilities, a config schema, a health check, and optional write methods. Pagination and rate limiting helpers live in `Pages` and `RateLimiter`.

## Config schema

`configSchema()` declares fields, types, and which values are required or secret. The host validates declared fields and uses the schema as documentation. Secret values are never echoed in validation errors.

## Security boundary

Plugin results travel through the same MCP tools as built-in connectors. PII redaction, knowledge-base team ACL, audit logging, and write approval apply to plugin data. Write methods on plugin, YAML, and MCP-proxy connectors run only while the host write gate is open, which happens after the normal write checks.

Plugins run in-process. Install only jars you trust. Optional SHA-256 pins in config reject a jar whose checksum does not match.
