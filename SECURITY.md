# Security

## Supported versions

Security fixes land on the latest `0.3.x` release.

## Reporting a vulnerability

Open a private GitHub security advisory on [code-int-123/oncall-lens](https://github.com/code-int-123/oncall-lens/security/advisories/new), or email the repository owner through GitHub. Do not file a public issue for an unpatched vulnerability.

Include the affected version, a short impact summary, and reproduction steps that do not use real production credentials.

## Handling secrets

- Load API tokens from the environment or a local config file that is not committed.
- The process redacts remembered secrets and common token patterns from logs and tool errors.
- Write tools stay unregistered unless `writesEnabled` or `ONCALL_LENS_WRITES_ENABLED` is set.
- Streamable HTTP binds to `127.0.0.1` by default. Shared deployments can require OIDC bearer tokens; see [docs/security.md](docs/security.md).
- The server does not send telemetry.

## Scope

This project calls official vendor HTTP APIs. It does not scrape websites or automate browser login.
