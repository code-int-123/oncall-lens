package io.oncalllens.config;

import io.oncalllens.security.SecretRedactor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConfigCoverageTest {
    @TempDir
    Path temp;

    @Test
    void loadsConnectorMetricsChangeSecurityAndPluginSections() throws Exception {
        Path yaml = temp.resolve("full.yaml");
        Files.writeString(yaml, """
                demo: false
                writesEnabled: true
                transport: http
                dataDir: %s
                http:
                  host: 127.0.0.1
                  port: 18080
                kb:
                  paths: [demo/kb]
                  store: kb.sqlite
                  storage: sqlite
                  embeddingProvider: hash
                  embeddingBatchSize: 4
                  embeddingMaxRetries: 2
                  embeddingRetryBackoffMs: 10
                  ingestOnStart: false
                  includeConfluence: false
                  defaultAllowedTeams: [sre]
                  spaceTeams:
                    ENG: [sre, payments]
                  openai:
                    baseUrl: https://api.openai.com/v1
                    apiKey: openai-key
                    model: text-embedding-3-small
                  azureOpenai:
                    endpoint: https://azure.example.test
                    deployment: embed
                    apiKey: azure-key
                  bedrock:
                    region: us-east-1
                    accessKey: ak
                    secretKey: sk
                  gemini:
                    apiKey: gemini-key
                  vertex:
                    project: demo
                    location: us-central1
                  cohere:
                    apiKey: cohere-key
                  voyage:
                    apiKey: voyage-key
                  mistral:
                    apiKey: mistral-key
                  jina:
                    apiKey: jina-key
                  ollama:
                    baseUrl: http://127.0.0.1:11434
                    model: all-minilm
                pagerduty:
                  apiToken: pd
                  apiBase: http://127.0.0.1:9
                opsgenie:
                  apiKey: og
                  apiBase: http://127.0.0.1:9
                sentry:
                  authToken: sentry
                  organization: lumencart
                  apiBase: http://127.0.0.1:9
                grafana:
                  url: http://127.0.0.1:9
                  token: grafana
                  prometheusDatasourceUid: prom
                  lokiDatasourceUid: loki
                datadog:
                  apiKey: dd
                  appKey: ddapp
                  site: datadoghq.com
                  apiBase: http://127.0.0.1:9
                jira:
                  baseUrl: http://127.0.0.1:9
                  email: a@example.test
                  apiToken: jira
                zendesk:
                  subdomain: lumencart
                  email: a@example.test
                  apiToken: zd
                  apiBase: http://127.0.0.1:9
                slack:
                  botToken: slack
                  apiBase: http://127.0.0.1:9
                confluence:
                  baseUrl: http://127.0.0.1:9
                  email: a@example.test
                  apiToken: conf
                servicenow:
                  instance: lumencart
                  token: sn
                  apiBase: http://127.0.0.1:9
                metrics:
                  sources:
                    - name: prom
                      type: prometheus
                      url: http://127.0.0.1:9
                    - name: influx
                      type: influxdb
                      url: http://127.0.0.1:9
                      token: influx
                      org: lumencart
                      bucket: metrics
                    - name: search
                      type: opensearch
                      url: http://127.0.0.1:9
                report:
                  templatesDir: templates
                  defaultFormat: markdown
                kubernetes:
                  apiUrl: http://127.0.0.1:9
                  token: kube
                  namespace: prod
                github:
                  token: gh
                  owner: lumencart
                  repo: checkout
                  apiBase: http://127.0.0.1:9
                argocd:
                  url: http://127.0.0.1:9
                  token: argo
                cloudtrail:
                  region: us-east-1
                  accessKey: ak
                  secretKey: sk
                  endpoint: http://127.0.0.1:9
                azureActivity:
                  subscriptionId: sub
                  accessToken: azure
                  endpoint: http://127.0.0.1:9
                tempo:
                  url: http://127.0.0.1:9
                  token: tempo
                jaeger:
                  url: http://127.0.0.1:9
                security:
                  oidc:
                    enabled: true
                    issuer: https://idp.example.test
                    audience: oncall-lens
                    jwksUri: https://idp.example.test/jwks
                    teamMapping:
                      sre-admins: sre
                  pii:
                    enabled: true
                    redactIps: true
                    extraPatterns: ["SECRET-[0-9]+"]
                  audit:
                    enabled: true
                    storage: sqlite
                    sqlitePath: audit.sqlite
                  approvals:
                    required: true
                    allowSelfApprove: false
                    expiryMinutes: 5
                  kb:
                    enforce: true
                plugins:
                  directory: plugins
                  requirePins: true
                  pins:
                    sample-connector.jar: "sha256:abc"
                  config:
                    sample:
                      service: checkout-api
                      token: plugin-secret
                httpConnectors:
                  - id: statuspage
                    displayName: Status
                    baseUrl: http://127.0.0.1:9
                    auth:
                      type: bearer
                      token: status-token
                    endpoints:
                      alerts:
                        path: /alerts
                        items: $.alerts
                        fields:
                          id: $.id
                          title: $.title
                    pagination:
                      style: page
                      pageSize: 10
                    rateLimit:
                      permitsPerSecond: 2
                      burst: 2
                mcpProxies:
                  - id: remote
                    url: http://127.0.0.1:8080
                    token: remote-token
                """.formatted(temp.toString()));
        AppConfig config = ConfigLoader.load(yaml, false, new SecretRedactor());
        assertEquals("http", config.transport);
        assertEquals(18080, config.httpPort);
        assertTrue(config.writesEnabled);
        assertEquals("hash", config.kb.embeddingProvider);
        assertEquals("pd", config.pagerduty.apiToken);
        assertEquals(3, config.metricsSources.size());
        assertEquals("prom", config.metricsSources.getFirst().name);
        assertTrue(config.security.oidc.enabled);
        assertEquals("sre", config.security.oidc.teamMapping.get("sre-admins"));
        assertTrue(config.plugins.requirePins);
        assertEquals("checkout-api", config.plugins.config.get("sample").get("service"));
        assertEquals(1, config.httpConnectors.size());
        assertEquals("statuspage", config.httpConnectors.getFirst().id);
        assertEquals("page", config.httpConnectors.getFirst().pagination.style);
        assertEquals(1, config.mcpProxies.size());
        assertEquals("remote", config.mcpProxies.getFirst().id);
        assertFalse(config.demo);
    }
}
