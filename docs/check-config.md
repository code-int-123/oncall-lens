# Check the configuration

```bash
java -jar target/oncall-lens.jar --check-config --config oncall-lens.yaml
```

```text
Config: oncall-lens.yaml
FAIL  github              incomplete: missing owner
OK    pagerduty           connected
FAIL  jira                the credentials were rejected (GET https://example.atlassian.net/rest/api/2/myself failed with HTTP 401: ...)
OK    metrics/prod-mimir  connected
2 ok, 2 failed, 0 not tested
```

The exit code is 0 when everything configured works. It is 1 when something fails, when nothing is configured, or when the config file does not exist. Logs go to stderr and the result goes to stdout.

- `OK`: the source answered a read-only request made with the configured credentials.
- `FAIL`: the source refused the request or could not be reached, or a setting is missing.
- `SKIP`: the source has no connection test. This applies to plugins without a `health()` method and YAML connectors without a `health` endpoint.

Sources without any settings are left out. Errors that stop the server from starting, such as a Grafana URL without a token, are reported one at a time.

## Limits

- It tests the connection and read access, not every permission. Slack is tested with `auth.test`, so a missing channel scope or a bot that is not in the channel is not reported. Write permissions are never tested.
- Kubernetes is found the same way as by the server, which includes `KUBECONFIG` and `~/.kube/config`. The current cluster is therefore tested even when the config file has no `kubernetes` section.
- Plugins and MCP proxy commands are started, as they are by the server.
- If OAuth refresh is configured, an expired token is refreshed and stored in the data directory, as at startup.
- Embedding, LLM, webhook, and bot settings are not tested.
