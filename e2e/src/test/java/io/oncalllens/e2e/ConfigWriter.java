package io.oncalllens.e2e;

import java.nio.file.Files;
import java.nio.file.Path;

final class ConfigWriter {
    private final E2eStack stack;

    ConfigWriter(E2eStack stack) {
        this.stack = stack;
    }

    Path writeStdio() throws Exception {
        Path path = E2ePaths.workDir().resolve("oncall-lens-stdio.yaml");
        Files.writeString(path, base(stack.stdioData, false, false, true, false));
        return path;
    }

    Path writeStdioReports() throws Exception {
        Path path = E2ePaths.workDir().resolve("oncall-lens-stdio-reports.yaml");
        Files.writeString(path, base(stack.stdioData, false, false, true, false, true));
        return path;
    }

    Path writeHttp() throws Exception {
        Path path = E2ePaths.workDir().resolve("oncall-lens-http.yaml");
        Files.writeString(path, base(stack.httpData, true, true, true, false, true));
        return path;
    }

    Path writeOauth() throws Exception {
        Path path = E2ePaths.workDir().resolve("oncall-lens-oauth.yaml");
        Files.writeString(path, base(stack.oauthData, false, false, false, true, false));
        return path;
    }

    Path writeK8s(Path dataDir, String server, String token) throws Exception {
        Path path = E2ePaths.workDir().resolve("oncall-lens-k8s.yaml");
        Files.writeString(path, base(dataDir, false, false, true, false, false) + """
                kubernetes:
                  server: %s
                  token: %s
                  namespace: default
                  insecureSkipTlsVerify: true
                """.formatted(server, token));
        return path;
    }

    private String base(Path dataDir, boolean http, boolean oidc, boolean slackBot, boolean slackOauth) {
        return base(dataDir, http, oidc, slackBot, slackOauth, http);
    }

    private String base(Path dataDir, boolean http, boolean oidc, boolean slackBot, boolean slackOauth, boolean pii) {
        String wm = stack.wiremockUrl();
        String kb = E2ePaths.e2eDir().resolve("kb").toAbsolutePath().toString();
        String slackBlock = slackOauth
                ? """
                slack:
                  botToken: ""
                  apiBase: %s
                  oauth:
                    clientId: slack-e2e
                    clientSecret: slack-e2e-secret
                    refreshToken: slack-refresh
                    tokenUrl: %s/api/oauth.v2.access
                """.formatted(wm, wm)
                : """
                slack:
                  botToken: xoxb-e2e
                  apiBase: %s
                """.formatted(wm);
        String httpBlock = http
                ? """
                transport: http
                http:
                  host: 127.0.0.1
                  port: %d
                """.formatted(stack.httpPort)
                : """
                transport: stdio
                """;
        String oidcBlock = oidc
                ? """
                  oidc:
                    enabled: true
                    issuer: %s
                    audience: oncall-lens
                    groupsClaim: groups
                    teamMapping:
                      sre: sre
                      payments: payments
                    adminGroups: []
                """.formatted(stack.keycloakIssuer())
                : """
                  oidc:
                    enabled: false
                """;
        return """
                demo: false
                writesEnabled: true
                dataDir: %s
                %s
                kb:
                  paths:
                    - %s
                  storage: postgres
                  postgres:
                    url: %s
                    user: oncalllens
                    password: oncalllens
                  embeddingProvider: hash
                  ingestOnStart: true
                  includeConfluence: true
                pagerduty:
                  apiToken: pd-e2e
                  apiBase: %s
                opsgenie:
                  apiKey: og-e2e
                  apiBase: %s
                sentry:
                  authToken: sentry-e2e
                  organization: lumencart
                  apiBase: %s
                grafana:
                  url: %s
                  token: %s
                  prometheusDatasourceUid: prometheus
                  lokiDatasourceUid: loki
                datadog:
                  apiKey: dd-api
                  appKey: dd-app
                  site: datadoghq.com
                  apiBase: %s
                jira:
                  baseUrl: %s
                  email: alex@lumencart.test
                  apiToken: jira-e2e
                zendesk:
                  subdomain: lumencart
                  email: alex@lumencart.test
                  apiToken: zendesk-e2e
                  apiBase: %s
                %s
                confluence:
                  baseUrl: %s
                  email: alex@lumencart.test
                  apiToken: confluence-e2e
                  spaceKey: OPS
                servicenow:
                  url: %s
                  user: snow
                  password: snow-e2e
                metrics:
                  sources:
                    - name: prometheus
                      type: prometheus
                      url: %s
                      defaultQuery: checkout_latency_ms{service="{service}"}
                    - name: influx
                      type: influxdb
                      url: %s
                      token: e2e-influx-token
                      org: lumencart
                      bucket: metrics
                      version: v2
                    - name: opensearch
                      type: opensearch
                      url: %s
                      index: metrics-checkout
                      logIndex: logs-checkout
                      defaultQuery: metric.value
                github:
                  token: ghp-e2e
                  owner: lumencart
                  repo: checkout-api
                  apiBase: %s
                argocd:
                  url: %s
                  token: argo-e2e
                cloudtrail:
                  region: us-east-1
                  accessKey: AKIAE2ETEST
                  secretKey: e2e-cloudtrail-secret
                  endpoint: %s/
                azureActivity:
                  subscriptionId: 00000000-0000-0000-0000-000000000001
                  accessToken: azure-e2e
                  endpoint: %s
                tempo:
                  url: %s
                security:
                %s
                  pii:
                    enabled: %s
                    redactIps: true
                  audit:
                    enabled: true
                    storage: postgres
                    postgres:
                      url: %s
                      user: oncalllens
                      password: oncalllens
                  approvals:
                    required: true
                    allowSelfApprove: %s
                    expiryMinutes: 15
                  oauth:
                    store: oauth.sqlite
                  kb:
                    enforce: true
                """.formatted(
                dataDir.toAbsolutePath(),
                httpBlock,
                kb,
                stack.postgresJdbc(),
                wm, wm, wm,
                stack.grafanaUrl(),
                stack.grafanaToken,
                wm, wm, wm,
                slackBlock,
                wm, wm,
                stack.prometheusUrl(),
                stack.influxUrl(),
                stack.searchUrl(),
                wm, wm, wm, wm,
                stack.tempoUrl(),
                oidcBlock,
                pii ? "true" : "false",
                stack.postgresJdbc(),
                http ? "false" : "true"
        );
    }
}
