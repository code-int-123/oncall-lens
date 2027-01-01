# Demo recording

A short terminal recording is enough to show demo mode. No vendor accounts are required.

## asciinema

```bash
./scripts/install-modules.sh
mvn -q -DskipTests package
asciinema rec docs/demo.cast --command 'bash scripts/demo.sh'
```

Play it back with `asciinema play docs/demo.cast`. Convert to GIF with [agg](https://github.com/asciinema/agg):

```bash
agg docs/demo.cast docs/demo.gif
```

## What the script does

`scripts/demo.sh` builds nothing by itself. It expects `target/oncall-lens.jar` and then calls MCP Inspector for:

1. `list_active_alerts` on `checkout-api`
2. `correlate_incident` for `INC-4821`
3. `suggest_root_causes` for the same incident
4. `lookup_cmdb_ci` for `checkout-api`
5. `generate_incident_report` for `INC-4821`

The sample incident is invented LumenCart data.
