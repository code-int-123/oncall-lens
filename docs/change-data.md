# Change and trace data

oncall-lens 0.3 reads deploy, cluster, cloud-audit, and trace history through official HTTP APIs. All of these sources are read-only. The JDK `HttpClient` is used; there is no Kubernetes, AWS, Azure, or Grafana SDK.

Demo mode returns invented LumenCart change and trace records for `checkout-api`. No cluster or vendor account is required.

## Tools

| Tool | Purpose |
| --- | --- |
| `list_change_sources` | Show which change and trace sources are enabled |
| `what_changed` | Merge changes and traces for one or more services in a time window |
| `search_traces` | Tempo TraceQL search, or Jaeger search by service |
| `get_trace` | Fetch one trace by id |

`what_changed` accepts `service`, comma-separated `services`, `windowMinutes`, or ISO-8601 `start`/`end`. The merged timeline includes connector change events (for example ServiceNow change requests) plus the sources below.

`correlate_incident`, `suggest_root_causes`, and `generate_incident_report` include these changes and traces in the correlation summary, root-cause evidence, and report timeline.

## Kubernetes

Reads Events, Deployments, ReplicaSet rollout history, and pod restart / `OOMKilled` state.

Auth, in order:

1. `kubernetes.server` + `kubernetes.token`
2. `kubernetes.kubeconfig` or `KUBECONFIG`
3. `~/.kube/config`
4. In-cluster service account (`KUBERNETES_SERVICE_HOST` and `/var/run/secrets/kubernetes.io/serviceaccount/`)

| Setting | YAML | Environment |
| --- | --- | --- |
| kubeconfig path | `kubernetes.kubeconfig` | `KUBECONFIG`, `ONCALL_LENS_KUBECONFIG` |
| API server | `kubernetes.server` | `KUBERNETES_SERVER` |
| Bearer token | `kubernetes.token` | `KUBERNETES_TOKEN` |
| Namespace | `kubernetes.namespace` | `KUBERNETES_NAMESPACE` |
| Skip TLS verify | `kubernetes.insecureSkipTlsVerify` | |

A minimal read-only RBAC manifest is in [k8s-rbac.yaml](k8s-rbac.yaml). Bind it to the service account or user that oncall-lens uses. The ClusterRole can `get` and `list` only.

## GitHub

Reads deployments, releases, merged pull requests, and Actions workflow runs.

| Setting | YAML | Environment |
| --- | --- | --- |
| Token | `github.token` | `GITHUB_TOKEN` |
| Owner | `github.owner` | `GITHUB_OWNER` |
| Single repo | `github.repo` | `GITHUB_REPO` |
| Repo list | `github.repos` | |
| API base | `github.apiBase` (default `https://api.github.com`) | `GITHUB_API_BASE` |

Use a fine-grained or classic token with read access to contents, deployments, pull requests, and actions.

## Argo CD

Reads application sync and health, plus `status.history` deploy records.

| Setting | YAML | Environment |
| --- | --- | --- |
| URL | `argocd.url` | `ARGOCD_URL` |
| Token | `argocd.token` | `ARGOCD_TOKEN` |

## AWS CloudTrail

Calls `LookupEvents` with the same JDK SigV4 signer used for Bedrock embeddings. Optional `LookupAttributes` filter on `ResourceName` when a service is supplied.

| Setting | YAML | Environment |
| --- | --- | --- |
| Region | `cloudtrail.region` | `CLOUDTRAIL_REGION`, `AWS_REGION` |
| Access key | `cloudtrail.accessKey` | `CLOUDTRAIL_ACCESS_KEY`, `AWS_ACCESS_KEY_ID` |
| Secret key | `cloudtrail.secretKey` | `CLOUDTRAIL_SECRET_KEY`, `AWS_SECRET_ACCESS_KEY` |
| Session token | `cloudtrail.sessionToken` | `AWS_SESSION_TOKEN` |

The IAM principal needs `cloudtrail:LookupEvents`.

## Azure Activity Log

Reads subscription management events from `management.azure.com`.

| Setting | YAML | Environment |
| --- | --- | --- |
| Subscription | `azureActivity.subscriptionId` | `AZURE_SUBSCRIPTION_ID` |
| Access token | `azureActivity.accessToken` | `AZURE_ACCESS_TOKEN` |

The token needs permission to read the Activity Log for that subscription.

## Grafana Tempo

TraceQL search uses `/api/search`. Trace fetch uses `/api/traces/{id}`. If `query` is omitted, the search is `{ resource.service.name="<service>" }`.

| Setting | YAML | Environment |
| --- | --- | --- |
| URL | `tempo.url` | `TEMPO_URL` |
| Token | `tempo.token` | `TEMPO_TOKEN` |
| Tenant | `tempo.tenant`, `tempo.tenantHeader` | `TEMPO_TENANT` |

## Jaeger

Uses the Jaeger query API: `/api/traces?service=` and `/api/traces/{id}`.

| Setting | YAML | Environment |
| --- | --- | --- |
| URL | `jaeger.url` | `JAEGER_URL` |
| Token | `jaeger.token` | `JAEGER_TOKEN` |

## Example YAML

```yaml
kubernetes:
  kubeconfig: ~/.kube/config
  namespace: prod
github:
  owner: lumencart
  repo: checkout-api
argocd:
  url: https://argocd.examplecorp.com
cloudtrail:
  region: us-east-1
azureActivity:
  subscriptionId: ""
tempo:
  url: https://tempo.examplecorp.com
jaeger:
  url: https://jaeger.examplecorp.com
```

Tokens belong in the environment, not in a committed file.
