# oncall-lens e2e results

- Date: 2027-01-01 21:20 UTC
- Commit: `863d0ab5e81b54608210201f0e713ad2f7eabd13`
- Branch: `main`
- Environment: Linux 6.12.120+, openjdk version "21.0.13.1" 2026-11-17
- Runtime: 912s
- Result: PASS
- Totals: 282 passed, 0 failed, 0 skipped, 282 tests

## Per-area results

| Area | Passed | Failed | Skipped |
| --- | ---: | ---: | ---: |
| change-source WireMock | 1 | 0 | 0 |
| concurrency | 1 | 0 | 0 |
| config errors | 3 | 0 | 0 |
| connector WireMock | 60 | 0 | 0 |
| MCP tools | 94 | 0 | 0 |
| embedding WireMock | 10 | 0 | 0 |
| golden report | 1 | 0 | 0 |
| HTTP MCP / OIDC | 5 | 0 | 0 |
| isolated backends | 7 | 0 | 0 |
| Keycloak extras | 3 | 0 | 0 |
| Kubernetes | 1 | 0 | 0 |
| Ollama embeddings | 1 | 0 | 0 |
| plugins | 5 | 0 | 0 |
| Postgres audit | 1 | 0 | 0 |
| resilience | 3 | 0 | 0 |
| scenario2 | 30 | 0 | 0 |
| scenario3 | 9 | 0 | 0 |
| scenario library | 27 | 0 | 0 |
| scenario security | 2 | 0 | 0 |
| security matrix | 6 | 0 | 0 |
| stdio MCP | 6 | 0 | 0 |
| scenario2 contracts | 6 | 0 | 0 |

## Cases

| Test | Status | Time (s) |
| --- | --- | ---: |
| `io.oncalllens.e2e.ChangeSourceWireMockE2eTest#githubArgoCloudTrailAndAzureChangesAppearInWhatChanged` | passed | 1.93 |
| `io.oncalllens.e2e.ConcurrencyE2eTest#parallelHttpToolCallsSucceed` | passed | 0.32 |
| `io.oncalllens.e2e.ConfigErrorE2eTest#unknownConnectorFailsStartupWithAClearError` | passed | 0.16 |
| `io.oncalllens.e2e.ConfigErrorE2eTest#missingSecretsFailStartupWithAClearError` | passed | 0.24 |
| `io.oncalllens.e2e.ConfigErrorE2eTest#invalidYamlFailsStartupWithAClearError` | passed | 0.14 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#happyPath(Case)[1]` | passed | 1.65 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#happyPath(Case)[2]` | passed | 1.51 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#happyPath(Case)[3]` | passed | 1.50 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#happyPath(Case)[4]` | passed | 1.48 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#happyPath(Case)[5]` | passed | 1.46 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#happyPath(Case)[6]` | passed | 1.48 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#happyPath(Case)[7]` | passed | 1.46 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#happyPath(Case)[8]` | passed | 1.49 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#happyPath(Case)[9]` | passed | 1.97 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#happyPath(Case)[10]` | passed | 1.48 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#authFailure(Case)[1]` | passed | 1.50 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#authFailure(Case)[2]` | passed | 1.53 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#authFailure(Case)[3]` | passed | 1.49 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#authFailure(Case)[4]` | passed | 1.53 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#authFailure(Case)[5]` | passed | 1.47 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#authFailure(Case)[6]` | passed | 1.55 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#authFailure(Case)[7]` | passed | 1.51 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#authFailure(Case)[8]` | passed | 1.52 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#authFailure(Case)[9]` | passed | 2.26 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#authFailure(Case)[10]` | passed | 1.59 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#rateLimitHonorsRetryAfter(Case)[1]` | passed | 1.60 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#rateLimitHonorsRetryAfter(Case)[2]` | passed | 1.55 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#rateLimitHonorsRetryAfter(Case)[3]` | passed | 1.53 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#rateLimitHonorsRetryAfter(Case)[4]` | passed | 1.69 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#rateLimitHonorsRetryAfter(Case)[5]` | passed | 1.51 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#rateLimitHonorsRetryAfter(Case)[6]` | passed | 1.52 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#rateLimitHonorsRetryAfter(Case)[7]` | passed | 1.43 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#rateLimitHonorsRetryAfter(Case)[8]` | passed | 1.45 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#rateLimitHonorsRetryAfter(Case)[9]` | passed | 1.97 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#rateLimitHonorsRetryAfter(Case)[10]` | passed | 1.54 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#emptyResults(Case)[1]` | passed | 1.41 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#emptyResults(Case)[2]` | passed | 1.43 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#emptyResults(Case)[3]` | passed | 1.44 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#emptyResults(Case)[4]` | passed | 1.52 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#emptyResults(Case)[5]` | passed | 1.44 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#emptyResults(Case)[6]` | passed | 1.61 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#emptyResults(Case)[7]` | passed | 1.52 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#emptyResults(Case)[8]` | passed | 1.42 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#emptyResults(Case)[9]` | passed | 1.94 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#emptyResults(Case)[10]` | passed | 1.39 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#pagination(Case)[1]` | passed | 1.47 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#pagination(Case)[2]` | passed | 1.43 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#pagination(Case)[3]` | passed | 1.44 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#pagination(Case)[4]` | passed | 1.48 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#pagination(Case)[5]` | passed | 1.62 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#pagination(Case)[6]` | passed | 1.49 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#pagination(Case)[7]` | passed | 1.45 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#pagination(Case)[8]` | passed | 1.44 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#pagination(Case)[9]` | passed | 1.98 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#pagination(Case)[10]` | passed | 1.48 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#malformedJson(Case)[1]` | passed | 1.51 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#malformedJson(Case)[2]` | passed | 1.45 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#malformedJson(Case)[3]` | passed | 1.63 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#malformedJson(Case)[4]` | passed | 1.50 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#malformedJson(Case)[5]` | passed | 1.48 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#malformedJson(Case)[6]` | passed | 1.50 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#malformedJson(Case)[7]` | passed | 1.46 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#malformedJson(Case)[8]` | passed | 1.53 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#malformedJson(Case)[9]` | passed | 2.06 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#malformedJson(Case)[10]` | passed | 1.53 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioHappyPath(String)[1]` | passed | 0.07 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioHappyPath(String)[2]` | passed | 0.01 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioHappyPath(String)[3]` | passed | 0.01 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioHappyPath(String)[4]` | passed | 0.01 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioHappyPath(String)[5]` | passed | 0.01 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioHappyPath(String)[6]` | passed | 0.02 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioHappyPath(String)[7]` | passed | 0.00 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioHappyPath(String)[8]` | passed | 0.01 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioHappyPath(String)[9]` | passed | 0.01 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioHappyPath(String)[10]` | passed | 0.00 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioHappyPath(String)[11]` | passed | 0.01 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioHappyPath(String)[12]` | passed | 0.00 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioHappyPath(String)[13]` | passed | 0.01 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioHappyPath(String)[14]` | passed | 0.02 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioHappyPath(String)[15]` | passed | 0.01 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioHappyPath(String)[16]` | passed | 0.01 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioHappyPath(String)[17]` | passed | 0.01 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioHappyPath(String)[18]` | passed | 0.04 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioHappyPath(String)[19]` | passed | 0.00 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioHappyPath(String)[20]` | passed | 0.01 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioHappyPath(String)[21]` | passed | 0.00 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioHappyPath(String)[22]` | passed | 0.01 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioHappyPath(String)[23]` | passed | 0.02 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpHappyPath(String)[1]` | passed | 0.04 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpHappyPath(String)[2]` | passed | 0.02 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpHappyPath(String)[3]` | passed | 0.01 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpHappyPath(String)[4]` | passed | 0.01 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpHappyPath(String)[5]` | passed | 0.01 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpHappyPath(String)[6]` | passed | 0.02 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpHappyPath(String)[7]` | passed | 0.01 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpHappyPath(String)[8]` | passed | 0.01 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpHappyPath(String)[9]` | passed | 0.01 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpHappyPath(String)[10]` | passed | 0.01 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpHappyPath(String)[11]` | passed | 0.01 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpHappyPath(String)[12]` | passed | 0.01 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpHappyPath(String)[13]` | passed | 0.01 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpHappyPath(String)[14]` | passed | 0.02 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpHappyPath(String)[15]` | passed | 0.01 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpHappyPath(String)[16]` | passed | 0.02 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpHappyPath(String)[17]` | passed | 0.02 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpHappyPath(String)[18]` | passed | 0.05 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpHappyPath(String)[19]` | passed | 0.01 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpHappyPath(String)[20]` | passed | 0.02 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpHappyPath(String)[21]` | passed | 0.01 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpHappyPath(String)[22]` | passed | 0.01 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpHappyPath(String)[23]` | passed | 0.02 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioErrorPath(String)[1]` | passed | 0.01 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioErrorPath(String)[2]` | passed | 0.01 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioErrorPath(String)[3]` | passed | 0.01 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioErrorPath(String)[4]` | passed | 0.00 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioErrorPath(String)[5]` | passed | 0.00 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioErrorPath(String)[6]` | passed | 0.00 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioErrorPath(String)[7]` | passed | 0.00 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioErrorPath(String)[8]` | passed | 0.00 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioErrorPath(String)[9]` | passed | 0.00 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioErrorPath(String)[10]` | passed | 0.00 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioErrorPath(String)[11]` | passed | 0.00 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioErrorPath(String)[12]` | passed | 0.00 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioErrorPath(String)[13]` | passed | 0.00 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioErrorPath(String)[14]` | passed | 0.00 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioErrorPath(String)[15]` | passed | 0.00 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioErrorPath(String)[16]` | passed | 0.00 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioErrorPath(String)[17]` | passed | 0.01 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioErrorPath(String)[18]` | passed | 0.00 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioErrorPath(String)[19]` | passed | 0.00 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioErrorPath(String)[20]` | passed | 0.01 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioErrorPath(String)[21]` | passed | 0.00 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioErrorPath(String)[22]` | passed | 0.00 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioErrorPath(String)[23]` | passed | 0.00 |
| `io.oncalllens.e2e.DemoToolsE2eTest#reportsRenderMarkdownJsonAndCustomTemplate` | passed | 1.47 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpErrorPath(String)[1]` | passed | 0.01 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpErrorPath(String)[2]` | passed | 0.01 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpErrorPath(String)[3]` | passed | 0.01 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpErrorPath(String)[4]` | passed | 0.01 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpErrorPath(String)[5]` | passed | 0.00 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpErrorPath(String)[6]` | passed | 0.00 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpErrorPath(String)[7]` | passed | 0.00 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpErrorPath(String)[8]` | passed | 0.00 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpErrorPath(String)[9]` | passed | 0.00 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpErrorPath(String)[10]` | passed | 0.01 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpErrorPath(String)[11]` | passed | 0.00 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpErrorPath(String)[12]` | passed | 0.00 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpErrorPath(String)[13]` | passed | 0.00 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpErrorPath(String)[14]` | passed | 0.00 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpErrorPath(String)[15]` | passed | 0.00 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpErrorPath(String)[16]` | passed | 0.00 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpErrorPath(String)[17]` | passed | 0.01 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpErrorPath(String)[18]` | passed | 0.00 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpErrorPath(String)[19]` | passed | 0.01 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpErrorPath(String)[20]` | passed | 0.01 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpErrorPath(String)[21]` | passed | 0.00 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpErrorPath(String)[22]` | passed | 0.00 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpErrorPath(String)[23]` | passed | 0.00 |
| `io.oncalllens.e2e.DemoToolsE2eTest#writeToolsHappyAndErrorOnStdioAndHttp` | passed | 0.12 |
| `io.oncalllens.e2e.EmbeddingWireMockE2eTest#embeddingHttpContract(String, String, String)[1]` | passed | 2.30 |
| `io.oncalllens.e2e.EmbeddingWireMockE2eTest#embeddingHttpContract(String, String, String)[2]` | passed | 1.59 |
| `io.oncalllens.e2e.EmbeddingWireMockE2eTest#embeddingHttpContract(String, String, String)[3]` | passed | 1.58 |
| `io.oncalllens.e2e.EmbeddingWireMockE2eTest#embeddingHttpContract(String, String, String)[4]` | passed | 1.52 |
| `io.oncalllens.e2e.EmbeddingWireMockE2eTest#embeddingHttpContract(String, String, String)[5]` | passed | 1.55 |
| `io.oncalllens.e2e.EmbeddingWireMockE2eTest#embeddingHttpContract(String, String, String)[6]` | passed | 1.48 |
| `io.oncalllens.e2e.EmbeddingWireMockE2eTest#embeddingHttpContract(String, String, String)[7]` | passed | 1.52 |
| `io.oncalllens.e2e.EmbeddingWireMockE2eTest#embeddingHttpContract(String, String, String)[8]` | passed | 1.72 |
| `io.oncalllens.e2e.EmbeddingWireMockE2eTest#embeddingHttpContract(String, String, String)[9]` | passed | 1.65 |
| `io.oncalllens.e2e.EmbeddingWireMockE2eTest#embeddingHttpContract(String, String, String)[10]` | passed | 1.61 |
| `io.oncalllens.e2e.GoldenReportE2eTest#incidentReportMatchesNormalisedSnapshot` | passed | 0.85 |
| `io.oncalllens.e2e.HttpMcpE2eTest#keycloakTokenIsAcceptedAndBadTokenIsRejected` | passed | 0.27 |
| `io.oncalllens.e2e.HttpMcpE2eTest#auditRowsAreWrittenToPostgres` | passed | 0.06 |
| `io.oncalllens.e2e.HttpMcpE2eTest#teamKbAclHidesSreNotesFromPayments` | passed | 0.12 |
| `io.oncalllens.e2e.HttpMcpE2eTest#piiIsRedactedOnHttp` | passed | 0.10 |
| `io.oncalllens.e2e.HttpMcpE2eTest#writeToolStaysPendingUntilAnotherUserApproves` | passed | 0.09 |
| `io.oncalllens.e2e.IsolatedBackendsE2eTest#prometheusInstantRangeLabelsAndAnomalies` | passed | 7.95 |
| `io.oncalllens.e2e.IsolatedBackendsE2eTest#lokiLogsThroughGrafana` | passed | 20.12 |
| `io.oncalllens.e2e.IsolatedBackendsE2eTest#openSearchMetricsAndLogs` | passed | 13.08 |
| `io.oncalllens.e2e.IsolatedBackendsE2eTest#jaegerSearchAndGetTrace` | passed | 1.93 |
| `io.oncalllens.e2e.IsolatedBackendsE2eTest#tempoSearchAndGetTrace` | passed | 22.12 |
| `io.oncalllens.e2e.IsolatedBackendsE2eTest#influxFluxQuery` | passed | 3.92 |
| `io.oncalllens.e2e.IsolatedBackendsE2eTest#victoriaMetricsSpeaksPromql` | passed | 12.84 |
| `io.oncalllens.e2e.KeycloakExtrasE2eTest#wrongIssuerIsRejected` | passed | 3.46 |
| `io.oncalllens.e2e.KeycloakExtrasE2eTest#wrongAudienceIsRejected` | passed | 3.46 |
| `io.oncalllens.e2e.KeycloakExtrasE2eTest#expiredTokenIsRejected` | passed | 13.49 |
| `io.oncalllens.e2e.KubernetesE2eTest#whatChangedSeesRolloutEventsAndOomKills` | passed | 0.40 |
| `io.oncalllens.e2e.OllamaE2eTest#ollamaEmbedsAndRetrievesKnowledge` | passed | 7.12 |
| `io.oncalllens.e2e.PluginE2eTest#mcpProxyConnectorReadsRemoteDemoServer` | passed | 4.12 |
| `io.oncalllens.e2e.PluginE2eTest#javaPluginJarLoadsFromPluginsDir` | passed | 1.39 |
| `io.oncalllens.e2e.PluginE2eTest#checksumPinRejectsTamperedJar` | passed | 0.78 |
| `io.oncalllens.e2e.PluginE2eTest#yamlConnectorReadsWireMock` | passed | 1.64 |
| `io.oncalllens.e2e.PluginE2eTest#pluginWriteGoesThroughApproval` | passed | 3.34 |
| `io.oncalllens.e2e.PostgresAuditE2eTest#postgresAuditIsAppendOnlyAndAcceptsConcurrentWrites` | passed | 5.16 |
| `io.oncalllens.e2e.ResilienceE2eTest#timeoutSurfacesPartialConnectorError` | passed | 1.51 |
| `io.oncalllens.e2e.ResilienceE2eTest#latencyStillReturnsAlerts` | passed | 1.53 |
| `io.oncalllens.e2e.ResilienceE2eTest#connectionResetSurfacesPartialConnectorError` | passed | 1.45 |
| `io.oncalllens.e2e.Scenario2E2eTest#largeDemoReportStaysWithinAResponse` | passed | 1.42 |
| `io.oncalllens.e2e.Scenario2E2eTest#vendorQuirksDoNotCrashAlertListing` | passed | 9.01 |
| `io.oncalllens.e2e.Scenario2E2eTest#readOnlyDataDirFailsStartupClearly` | passed | 0.68 |
| `io.oncalllens.e2e.Scenario2E2eTest#gzipAndRateLimitHeadersAreAccepted` | passed | 1.43 |
| `io.oncalllens.e2e.Scenario2E2eTest#concurrentApprovalsApplyAWriteOnce` | passed | 3.66 |
| `io.oncalllens.e2e.Scenario2E2eTest#malformedJsonRpcDoesNotKillTheNextCall` | passed | 1.11 |
| `io.oncalllens.e2e.Scenario2E2eTest#timelineTruncatesALargeAlertWindow` | passed | 3.69 |
| `io.oncalllens.e2e.Scenario2E2eTest#ipv6EndpointAndDnsFailureAreHandled` | passed | 2.90 |
| `io.oncalllens.e2e.Scenario2E2eTest#kubernetesPartialDenialStillReturnsReadableResources` | passed | 3.07 |
| `io.oncalllens.e2e.Scenario2E2eTest#olderProtocolVersionStillInitializes` | passed | 0.97 |
| `io.oncalllens.e2e.Scenario2E2eTest#unknownToolAndBadArgumentsReturnErrors` | passed | 1.50 |
| `io.oncalllens.e2e.Scenario2E2eTest#mixedLanguageKnowledgeBaseReturnsTheMatchingNote` | passed | 1.47 |
| `io.oncalllens.e2e.Scenario2E2eTest#httpProxyAndNoProxyAreHonoured` | passed | 2.96 |
| `io.oncalllens.e2e.Scenario2E2eTest#seededSecretsStayOutOfToolErrors` | passed | 3.02 |
| `io.oncalllens.e2e.Scenario2E2eTest#lowHeapStillServesDemoCalls` | passed | 2.93 |
| `io.oncalllens.e2e.Scenario2E2eTest#hostnameMismatchAndExpiredCertFailClosed` | passed | 5.23 |
| `io.oncalllens.e2e.Scenario2E2eTest#oldAndFutureTimestampsDoNotCrashTheReport` | passed | 3.09 |
| `io.oncalllens.e2e.Scenario2E2eTest#manyHttpClientsAndADisconnectLeaveTheServerUsable` | passed | 2.67 |
| `io.oncalllens.e2e.Scenario2E2eTest#gracefulShutdownWaitsForTheProcessToExit` | passed | 3.33 |
| `io.oncalllens.e2e.Scenario2E2eTest#tlsFailuresStaySafeAndACustomCaIsTrusted` | passed | 3.92 |
| `io.oncalllens.e2e.Scenario2E2eTest#configChangesRequireARestart` | passed | 3.70 |
| `io.oncalllens.e2e.Scenario2GapsE2eTest#approveAndExpireTogetherDoNotApplyTheWrite` | passed | 3.35 |
| `io.oncalllens.e2e.Scenario2GapsE2eTest#version030DataDirOpensUnder040` | passed | 1.59 |
| `io.oncalllens.e2e.Scenario2GapsE2eTest#loopingPagerDutyPageStops` | passed | 3.08 |
| `io.oncalllens.e2e.Scenario2GapsE2eTest#pluginSeesOnlyItsOwnConfig` | passed | 2.57 |
| `io.oncalllens.e2e.Scenario2GapsE2eTest#rateLimitResetHeaderIsHonoured` | passed | 4.00 |
| `io.oncalllens.e2e.Scenario2GapsE2eTest#cancelledCallLeavesTheSessionUsable` | passed | 2.84 |
| `io.oncalllens.e2e.Scenario2GapsE2eTest#onePartitionedConnectorDoesNotHideTheHealthyOne` | passed | 7.60 |
| `io.oncalllens.e2e.Scenario2GapsE2eTest#sqliteAuditTamperIsVisibleAndDocumented` | passed | 1.40 |
| `io.oncalllens.e2e.Scenario2GapsE2eTest#fullDataDirFailsClearly` | passed | 0.98 |
| `io.oncalllens.e2e.Scenario3E2eTest#maintenanceHandoffSlackTicketsAndFlagsAreHandled` | passed | 1.76 |
| `io.oncalllens.e2e.Scenario3E2eTest#recurringAndReopenedIncidentsStayLinked` | passed | 1.56 |
| `io.oncalllens.e2e.Scenario3E2eTest#publicOutagePatternsProduceASensibleReport` | passed | 7.69 |
| `io.oncalllens.e2e.Scenario3E2eTest#slowBurnAndCascadeAndRetryAreVisibleInTheReport` | passed | 1.80 |
| `io.oncalllens.e2e.Scenario3E2eTest#noisyAlertsDoNotHideTheRealIncident` | passed | 2.71 |
| `io.oncalllens.e2e.Scenario3E2eTest#knowledgeBasePrefersNewerDocsAndReadsAwkwardPdfs` | passed | 1.62 |
| `io.oncalllens.e2e.Scenario3E2eTest#coincidentalDeployIsNotRankedAbovePoolEvidence` | passed | 1.57 |
| `io.oncalllens.e2e.Scenario3E2eTest#reportsComplianceAndClientMisbehaviour` | passed | 1.92 |
| `io.oncalllens.e2e.Scenario3E2eTest#webhookFixturesCoverReplayOrderingAndSignatures` | passed | 0.00 |
| `io.oncalllens.e2e.ScenarioLibraryE2eTest#nullMissingAndVeryLongFields` | passed | 3.94 |
| `io.oncalllens.e2e.ScenarioLibraryE2eTest#incidentWithNoRootCauseSaysUnknown` | passed | 2.00 |
| `io.oncalllens.e2e.ScenarioLibraryE2eTest#certificateExpiry` | passed | 2.19 |
| `io.oncalllens.e2e.ScenarioLibraryE2eTest#pluginThrowHangAndHugePayloadStayContained` | passed | 51.81 |
| `io.oncalllens.e2e.ScenarioLibraryE2eTest#slowSourceTimesOutAndReportContinues` | passed | 3.75 |
| `io.oncalllens.e2e.ScenarioLibraryE2eTest#timeZonesDstSkewAndOutOfOrderEvents` | passed | 6.61 |
| `io.oncalllens.e2e.ScenarioLibraryE2eTest#dbConnectionPoolExhaustion` | passed | 3.78 |
| `io.oncalllens.e2e.ScenarioLibraryE2eTest#configChangeFromCloudAuditLog` | passed | 3.67 |
| `io.oncalllens.e2e.ScenarioLibraryE2eTest#unusualPiiFormatsAreRedacted` | passed | 1.67 |
| `io.oncalllens.e2e.ScenarioLibraryE2eTest#prometheusNanAndInfDoNotBreakAnomalyDetection` | passed | 2.49 |
| `io.oncalllens.e2e.ScenarioLibraryE2eTest#partialOutageStillProducesReportAndMarksMissingSource` | passed | 1.72 |
| `io.oncalllens.e2e.ScenarioLibraryE2eTest#badDeployCausesLatencySpike` | passed | 2.15 |
| `io.oncalllens.e2e.ScenarioLibraryE2eTest#expiredOauthRefreshFailureIsMarkedMissing` | passed | 1.82 |
| `io.oncalllens.e2e.ScenarioLibraryE2eTest#unicodeTicketsSlackAndKnowledgeBase` | passed | 6.61 |
| `io.oncalllens.e2e.ScenarioLibraryE2eTest#pathTraversalInTemplatesDirIsRejected` | passed | 1.58 |
| `io.oncalllens.e2e.ScenarioLibraryE2eTest#noisyNeighbourCpuThrottle` | passed | 2.17 |
| `io.oncalllens.e2e.ScenarioLibraryE2eTest#restartKeepsPersistedKnowledgeBase` | passed | 2.92 |
| `io.oncalllens.e2e.ScenarioLibraryE2eTest#rateLimitStormDoesNotBlockTheReport` | passed | 3.70 |
| `io.oncalllens.e2e.ScenarioLibraryE2eTest#emptySourcesStillProduceAReport` | passed | 1.78 |
| `io.oncalllens.e2e.ScenarioLibraryE2eTest#postgresRestartMidRun` | passed | 2.32 |
| `io.oncalllens.e2e.ScenarioLibraryE2eTest#dependencyOutageUpstream5xx` | passed | 2.08 |
| `io.oncalllens.e2e.ScenarioLibraryE2eTest#promptInjectionIsTreatedAsData` | passed | 3.37 |
| `io.oncalllens.e2e.ScenarioLibraryE2eTest#memoryLeakOomKillLoop` | passed | 2.04 |
| `io.oncalllens.e2e.ScenarioLibraryE2eTest#hugeAlertVolumePaginates` | passed | 114.08 |
| `io.oncalllens.e2e.ScenarioLibraryE2eTest#duplicateAlertsAcrossPagerDutyAndOpsgenieAreDeduped` | passed | 3.34 |
| `io.oncalllens.e2e.ScenarioLibraryE2eTest#overlappingIncidentsDoNotCrossContaminate` | passed | 3.57 |
| `io.oncalllens.e2e.ScenarioLibraryE2eTest#flappingAlert` | passed | 3.22 |
| `io.oncalllens.e2e.ScenarioSecurityE2eTest#algNoneHs256WrongKidAndExpiredTokensAreRejected` | passed | 0.15 |
| `io.oncalllens.e2e.ScenarioSecurityE2eTest#aclHidesSreSnippetsFromPaymentsSearchAndReport` | passed | 0.41 |
| `io.oncalllens.e2e.SecurityMatrixE2eTest#sameUserCannotApproveWhenSelfApproveIsOff` | passed | 0.32 |
| `io.oncalllens.e2e.SecurityMatrixE2eTest#httpRedactsEmailWhenRedactionIsOn` | passed | 0.05 |
| `io.oncalllens.e2e.SecurityMatrixE2eTest#expiredApprovalIsRejected` | passed | 68.58 |
| `io.oncalllens.e2e.SecurityMatrixE2eTest#auditLogRecordsToolUserAndStatus` | passed | 0.14 |
| `io.oncalllens.e2e.SecurityMatrixE2eTest#aclHidesSreNotesFromPaymentsTeam` | passed | 0.09 |
| `io.oncalllens.e2e.SecurityMatrixE2eTest#stdioLeavesEmailVisibleWhenRedactionIsOff` | passed | 1.59 |
| `io.oncalllens.e2e.StdioMcpE2eTest#everyReadToolReturnsStackData` | passed | 1.12 |
| `io.oncalllens.e2e.StdioMcpE2eTest#knowledgeBaseReturnsTheRunbook` | passed | 0.01 |
| `io.oncalllens.e2e.StdioMcpE2eTest#listsReadAndWriteTools` | passed | 0.03 |
| `io.oncalllens.e2e.StdioMcpE2eTest#whatChangedFindsTheBadDeploy` | passed | 0.05 |
| `io.oncalllens.e2e.StdioMcpE2eTest#oauthRefreshUsesWireMockTokenEndpoint` | passed | 1.77 |
| `io.oncalllens.e2e.StdioMcpE2eTest#incidentReportTimelineKeepsDeploySpikeAlertAndTicketInOrder` | passed | 0.43 |
| `io.oncalllens.e2e.VendorOpenApiContractE2eTest#publishedSpecContainsThePathsWeCall(String, String, List)[1]` | passed | 0.04 |
| `io.oncalllens.e2e.VendorOpenApiContractE2eTest#publishedSpecContainsThePathsWeCall(String, String, List)[2]` | passed | 0.11 |
| `io.oncalllens.e2e.VendorOpenApiContractE2eTest#publishedSpecContainsThePathsWeCall(String, String, List)[3]` | passed | 0.00 |
| `io.oncalllens.e2e.VendorOpenApiContractE2eTest#publishedSpecContainsThePathsWeCall(String, String, List)[4]` | passed | 0.01 |
| `io.oncalllens.e2e.VendorOpenApiContractE2eTest#publishedSpecContainsThePathsWeCall(String, String, List)[5]` | passed | 0.00 |
| `io.oncalllens.e2e.VendorOpenApiContractE2eTest#publishedSpecContainsThePathsWeCall(String, String, List)[6]` | passed | 0.00 |

## Sample generated incident report

```markdown
# Incident report: checkout-api p99 latency above 2s

- Incident id: PINC4821
- Service: checkout-api
- Severity: critical
- Impact: 3 related ticket(s). Linked to PINC4821 after 2.14.0 deploy Blast radius: checkout-api.
- Status: triggered
- Started: 2027-01-01T20:28:00.000000000Z
- Detected: 2027-01-01T20:28:00.000000000Z
- Resolved: unknown
- Window: 2027-01-01T19:40:26.460202974Z to 2027-01-01T21:10:26.460202974Z

## Summary

Correlation for checkout-api: 4 alerts, 2 error groups, 5 log lines, 10 changes, 1 traces, 3 tickets. Recent change: Deploy checkout-api 2.14.0. Top error: RedisTimeoutException: timeout waiting for idle object. Prometheus snapshot via Grafana datasource proxy.

## Timeline

- 2027-01-01T20:06:00.000000000Z [change] Merged PR #214 checkout-api reduce Redis pool (github 214)
- 2027-01-01T20:16:00.000000000Z [change] Argo CD sync of checkout-api revision 2.14.0 (argocd checkout-api-12)
- 2027-01-01T20:16:00.000000000Z [change] Azure Publish checkout-api (Succeeded) on /subscriptions/00000000-0000-0000-0000-000000000001/resourceGroups/lumencart/providers/Microsoft.Web/sites/checkout-api (azure-activity az-2140)
- 2027-01-01T20:16:00.000000000Z [change] CloudTrail UpdateFunctionCode on checkout-api (cloudtrail ct-2140)
- 2027-01-01T20:16:00.000000000Z [change] Deploy checkout-api 2.14.0 (datadog 9001)
- 2027-01-01T20:16:00.000000000Z [change] GitHub deployment of lumencart/checkout-api v2.14.0 to prod: checkout-api 2.14.0 bad deploy (github 501)
- 2027-01-01T20:16:00.000000000Z [change] GitHub release lumencart/checkout-api v2.14.0 checkout-api 2.14.0 (github 77)
- 2027-01-01T20:16:00.000000000Z [change] Actions deploy-checkout-api completed/success on main (github 8801)
- 2027-01-01T20:16:00.000000000Z [change] checkout-api 2.14.0: reduced Redis pool maxTotal from 50 to 8 (servicenow CHG0032140)
- 2027-01-01T20:17:00.000000000Z [change] Argo CD checkout-api sync=Synced health=Degraded (argocd checkout-api-status)
- 2027-01-01T20:28:00.000000000Z [alert] checkout-api error rate above 10 percent (datadog 2201)
- 2027-01-01T20:28:00.000000000Z [alert] checkout-api p99 latency above 2s (pagerduty PINC4821)
- 2027-01-01T20:28:00.000000000Z [alert] checkout-api p99 latency above 2s (servicenow INC0010001)
- 2027-01-01T20:28:00.000000000Z [metric_anomaly] checkout_latency value 2400.0 vs baseline 207.173 (influx checkout_latency)
- 2027-01-01T20:28:00.000000000Z [metric_anomaly] checkout-api value 2400.0 vs baseline 209.615 (opensearch checkout-api)
- 2027-01-01T20:28:00.000000000Z [trigger_log_entry] Triggered through the API (pagerduty PINC4821)
- 2027-01-01T20:28:30.000000000Z [alert] checkout-api timeout rate elevated (opsgenie og-991)
- 2027-01-01T20:31:00.000000000Z [error] RedisTimeoutException in PaymentAuthorizer (datadog 2027-01-01T20:31:00Z:checkout-api)
- 2027-01-01T20:31:00.000000000Z [error] RedisTimeoutException: timeout waiting for idle object (sentry 1842)
- 2027-01-01T20:31:00.000000000Z [log] RedisTimeoutException in PaymentAuthorizer (datadog checkout-api)
- 2027-01-01T20:31:00.000000000Z [log] ERROR RedisTimeoutException: timeout waiting for idle object (grafana checkout-api)
- 2027-01-01T20:31:00.000000000Z [trace] POST /checkout 2400ms (tempo 4bf92f3577b34da6a3ce929d0e0e4736)
- 2027-01-01T20:36:00.000000000Z [ticket] INC: checkout-api latency and payment timeouts (jira JSM-331)
- 2027-01-01T20:36:00.000000000Z [ticket] checkout-api p99 latency above 2s (servicenow INC0010001)
- 2027-01-01T20:37:00.000000000Z [ticket] checkout-api spinner after Pay (zendesk 18421)
- 2027-01-01T20:38:00.000000000Z [chat] alex: PINC4821 firing. checkout-api p99 > 2s after 2.14.0. (chat inc-4821)
- 2027-01-01T20:39:30.000000000Z [chat] sam: Page alex@lumencart.test and roll back Redis pool. Phone 415-555-0142. (chat inc-4821)
- 2027-01-01T21:06:00.000000000Z [log] ERROR checkout-api payment authorize failed after 2.14.0 deploy (grafana checkout-api)
- 2027-01-01T21:07:10.137000000Z [log] WARN checkout-api p99 latency 2400ms after Redis pool maxTotal dropped from 50 to 8 (grafana checkout-api)
- 2027-01-01T21:07:10.137000000Z [log] ERROR RedisTimeoutException: timeout waiting for idle object after checkout-api 2.14.0 deploy (grafana checkout-api)
- unknown [note] Investigating Redis pool after 2.14.0 deploy. Reporter alex@lumencart.test (pagerduty PINC4821)

## Suspected root cause

Regression introduced by Normal CHG0032140

Confidence: 0.68

A change landed shortly before the incident window: checkout-api 2.14.0: reduced Redis pool maxTotal from 50 to 8

These are ranked hypotheses, not confirmed root causes. Confidence is an estimate from overlapping signals and cited sources. Verify each item with the recommended checks before acting.

Evidence:
- change / servicenow: checkout-api 2.14.0: reduced Redis pool maxTotal from 50 to 8 (CHG0032140)
- alert / opsgenie: checkout-api timeout rate elevated (og-991)
- kb / local: checkout-api latency runbook (/agent/repos/tmp-4d04b4c80dd00b59/e2e/kb/checkout-api-latency.md)
- kb / OPS: checkout-api latency runbook (http://localhost:34128/wiki/spaces/OPS/pages/9001)
- kb / local: SRE Redis pool notes (/agent/repos/tmp-4d04b4c80dd00b59/e2e/kb/sre-redis-notes.md)

## Knowledge-base matches

- checkout-api latency runbook (local, /agent/repos/tmp-4d04b4c80dd00b59/e2e/kb/checkout-api-latency.md, score 0.492): # checkout-api latency runbook If checkout-api p99 latency jumps after a deploy, inspect the Redis connection pool. The 2.14.0 change reduced `maxTotal` from 50 to 8 and caused `RedisTimeoutException`. Restore the previous pool size, then watch p99 and error rate for fifteen minutes. Contact the payments on-call if authorizations continue to time out.
- checkout-api latency runbook (OPS, http://localhost:34128/wiki/spaces/OPS/pages/9001, score 0.425): Inspect Redis pool wait time and maxTotal after a checkout-api deploy.
- SRE Redis pool notes (local, /agent/repos/tmp-4d04b4c80dd00b59/e2e/kb/sre-redis-notes.md, score 0.337): # SRE Redis pool notes Internal SRE notes for the checkout-api Redis pool. These details stay on the sre team. Rollback maxTotal to 50 and drain waiters before reopening traffic.

## Actions taken

- sam: Page alex@lumencart.test and roll back Redis pool. Phone 415-555-0142.

## Follow-up action items

- Diff the latest deploy against the previous version
- Check whether rollback restores latency and error rate
- Confirm feature flags flipped in the same window

## Open questions

- Resolution time is unknown from the connected sources.

## Sources

- opsgenie
- pagerduty
- datadog
- servicenow
- sentry
- github
- argocd
- cloudtrail
- azure-activity
- tempo
- jira
- zendesk
- prometheus
- influx
- opensearch
- chat

This report is assembled from connected sources. Missing fields are marked unknown. Suspected causes are hypotheses, not confirmed findings.
```


## Bugs found by tests

| Scenario | Symptom | Fix | Commit |
| --- | --- | --- | --- |
| Wrong OIDC issuer | HTTP MCP returned 500 when JWKS discovery used the rejected issuer | Check issuer, audience, and expiry before key lookup; map auth failures to 401 | `d70cdbe` |
| Duplicate PagerDuty and Opsgenie alerts | The same page appeared twice in `list_active_alerts` and the report | Merge pagerduty/opsgenie alerts with the same service and title within 15 minutes | `d70cdbe` |
| ServiceNow incident with the same title | Dedup also merged ServiceNow with PagerDuty | Restrict merge to pagerduty and opsgenie | `d70cdbe` |
| Overlapping incidents | Correlation fetched chat from a guessed channel when none was supplied | Fetch chat only when the caller provides a channel | `d70cdbe` |
| Incident with no root cause | The report named a weak or KB-only hypothesis | Return suspected cause `unknown` when evidence is missing or confidence is below 0.35 | `d70cdbe` |
| Partial connector outage | Failed sources were omitted from the report | Record `missing:` sources and `Missing source:` open questions | `d70cdbe` |
| Offset timestamps and DST | `2026-03-08T03:30:00-04:00` failed `Instant.parse` | Accept offset, zone, local, and epoch timestamps | `d70cdbe` |
| Clock skew | Alerts a few seconds in the future were dropped | Allow 300 seconds of future skew | `d70cdbe` |
| Prometheus NaN/Inf | Non-finite samples poisoned anomaly detection and Grafana snapshots | Skip non-finite samples | `d70cdbe` |
| 10k alert volume | PagerDuty and Opsgenie stopped after 500 alerts | Raise the page cap and apply the caller limit after dedup | `d70cdbe` |
| Slow sources | HTTP timeout was fixed at 30s | Honour `ONCALL_LENS_HTTP_TIMEOUT_SECONDS` | `d70cdbe` |
| Plugin huge payload or hang | A plugin could stall the tool call or return an unbounded list | Time out plugin calls and cap lists and text | `d70cdbe` |
| Unusual PII | Obfuscated email and SSN values were left in tool output | Redact those formats | `d70cdbe` |
| Postgres restart mid-run | KB search and audit writes failed on a closed JDBC connection | Reconnect and retry once | `d70cdbe` |
| Golden incident lookup | Opsgenie 404 for a PagerDuty id marked Opsgenie missing and dumped the WireMock body | Treat 404 as not found and collapse vendor error bodies | `d70cdbe` |
| Mustache raw tag | `{{{raw}}}` was escaped | Render triple-brace tags before double-brace tags | `d70cdbe` |
| Empty knowledge-base registry | Search auto-ingest threw when the registry was null | Skip connector fetch when no registry is attached | `d70cdbe` |
| Template path traversal | Already rejected; scenario test locks the behaviour | `ReportRenderer` rejects `..` and path separators | `d70cdbe` |
| Golden incident report | Trace duration jumped to about 36 minutes, or the trace disappeared from the report | Seed the checkout trace once, poll Tempo blocks every second, and merge an unbounded Tempo search with the windowed search | `d70cdbe` |
| Golden timeline order | Tied metric peaks picked whichever sample arrived last, so anomaly time and report order changed between runs | Keep the earliest sample when peak deviation ties, and break timeline timestamp ties by kind, source, and ref | `d70cdbe` |
| Timeline timestamp order | `Instant.toString()` drops trailing zeros, so a whole-second event sorted after a later event in the same second | Sort timeline rows by instant and render fixed-width nanosecond timestamps | `d70cdbe` |
| Golden anomaly order | OpenSearch minute buckets landed before or after the Opsgenie alert depending on the wall-clock second | Align the scenario clock to the minute so histogram buckets stay ordered | `d70cdbe` |
| Repeated vendor page | A PagerDuty, Slack, or connector-api cursor that repeated kept paging | Stop when a page adds no new ids or the cursor repeats | `b25862d` |
| Gzip vendor response | A gzip body was parsed as JSON and the alert list failed | Decode `Content-Encoding: gzip` before parsing | `b25862d` |
| Rate-limit reset header | A 429 with only `X-RateLimit-Reset` retried immediately | Wait for the reset header, capped at 5 seconds | `b25862d` |
| Jira custom title and comments | A custom field title was dropped, and comments used the unpublished v2 string body | Fall back to `customfield_*` and post the v3 document, with a v2 fallback | `b25862d` |
| ServiceNow renamed title | `u_short_description` left the incident title empty | Fall back from `short_description` to `u_short_description` and `description` | `b25862d` |
| Kubernetes partial denial | A 403 on events, replicasets, or pods hid deployment changes | Catch each resource failure and still return the readable changes | `b25862d` |
| Large alert window | Hundreds of alerts produced an unbounded timeline | Keep the first 500 events and add a truncation summary | `b25862d` |
| Malformed stdio JSON-RPC | One non-JSON line stopped the stdio session from answering the next call | Drop lines that are not JSON before the MCP transport reads them | `b25862d` |
| Phone redaction of UUIDs | HTTP PII redaction rewrote a pending-action UUID, so approval returned unknown action | Leave UUID tokens unchanged while still redacting phone numbers | `b25862d` |
| Proxy, custom CA, and HTTP port | Connector calls ignored `HTTP_PROXY`/`NO_PROXY` and a custom CA bundle, and the HTTP e2e helper did not set the listen port | Honour proxy env and system properties, merge `ONCALL_LENS_CA_BUNDLE`, and pass `ONCALL_LENS_HTTP_PORT` | `b25862d` |
| Coincidental deploy ranked as the cause | A nearby deploy outranked pool, certificate, and upstream evidence | Boost a change only when its summary names the same cause family, and prefer the change that does | `863d0ab` |
| Cascade alerts dropped from the report | Correlating one service hid upstream alerts on dependent services, so blast radius stayed local | Keep other-service alerts when titles overlap the incident or the signals name an upstream fault | `863d0ab` |
| Reopened PagerDuty incidents omitted | `list_active_alerts` requested only triggered and acknowledged incidents | Also request `reopened` | `863d0ab` |
| Offset timestamps without a colon | Jira times such as `+0800` parsed as null | Insert the colon before `OffsetDateTime` parsing | `863d0ab` |
| Approved audit deletion failed | Approving `forget_user_data` or `purge_expired_audit` returned unknown write tool | Execute those approved writes against the audit log | `863d0ab` |
| Repeat-call hint on a second read | A legitimate second identical report call appended a loop warning and changed the golden report | Emit the hint from the third identical call within 5 seconds | `863d0ab` |
| Overlapping incidents shared generic tokens | Titles that only shared `unique` and `token` were treated as the same incident | Ignore those generic tokens when linking related alerts | `863d0ab` |

## Nightly

`./scripts/e2e.sh nightly` last passed on the scenario2 tree: 2 tests, 0 failed, runtime 630s. Scenario3 did not change those nightly tests, and they stay out of the per-push suite.

| Test | Status | Time (s) |
| --- | --- | ---: |
| `NightlySoakE2eTest#fiftyThousandKnowledgeChunksStaySearchable` | passed | 23.22 |
| `NightlySoakE2eTest#tenMinuteMixedCallsDoNotLeakThreadsOrHeap` | passed | 602.86 |

## Coverage

Unit-test JaCoCo, measured on the main module after `mvn test`. No classes are excluded from the report.

| Scope | Instructions | Branches |
| --- | ---: | ---: |
| Overall | 87.7% | 66.1% |
| io.oncalllens | 52.8% | 54.3% |
| io.oncalllens.analysis | 98.1% | 82.5% |
| io.oncalllens.change | 87.5% | 58.7% |
| io.oncalllens.config | 90.6% | 64.5% |
| io.oncalllens.connector | 93.2% | 77.0% |
| io.oncalllens.connector.confluence | 86.5% | 58.3% |
| io.oncalllens.connector.datadog | 89.9% | 56.9% |
| io.oncalllens.connector.demo | 98.1% | 69.8% |
| io.oncalllens.connector.grafana | 92.5% | 60.3% |
| io.oncalllens.connector.jira | 95.7% | 67.2% |
| io.oncalllens.connector.mcp | 85.2% | 65.1% |
| io.oncalllens.connector.opsgenie | 83.2% | 66.7% |
| io.oncalllens.connector.pagerduty | 88.0% | 73.5% |
| io.oncalllens.connector.plugin | 79.1% | 60.6% |
| io.oncalllens.connector.sentry | 94.4% | 57.1% |
| io.oncalllens.connector.servicenow | 89.9% | 62.9% |
| io.oncalllens.connector.slack | 93.0% | 75.9% |
| io.oncalllens.connector.yaml | 93.3% | 71.8% |
| io.oncalllens.connector.zendesk | 100.0% | 66.7% |
| io.oncalllens.http | 79.4% | 64.9% |
| io.oncalllens.json | 91.5% | 76.9% |
| io.oncalllens.kb | 82.2% | 63.6% |
| io.oncalllens.mcp | 88.8% | 60.5% |
| io.oncalllens.metrics | 86.6% | 60.9% |
| io.oncalllens.model | 89.4% | 0.0% |
| io.oncalllens.report | 92.6% | 71.0% |
| io.oncalllens.security | 82.3% | 64.6% |
| io.oncalllens.tools | 83.0% | 66.4% |

The root package is mostly `OncallLensApplication` stdio and HTTP serve loops, which the e2e suite exercises in a separate JVM that is not merged into this JaCoCo report. `io.oncalllens.model` has no branches. Remaining branch gaps are concentrated in MCP transport setup, HTTP retry paths, plugin loading, and vendor connector optional fields.

Scenario3 keeps 1,000 noise alerts from hiding the critical page by ranking severity before the caller limit. `list_active_alerts` now caps a broad request at 200 rows and reports `matched` plus `truncated`. oncall-lens 0.4 has no inbound webhook receiver; `e2e/fixtures/webhooks/` holds invented replay, ordering, signature, and burst fixtures for a later receiver. Feature-flag changes are mapped through `config/examples/feature-flags.yaml`.

## What did not run here

- Live PagerDuty, Opsgenie, Jira, Slack, GitHub, Datadog, Sentry, Zendesk, ServiceNow, Confluence, CloudTrail, and Azure APIs. WireMock stands in for those HTTP contracts.
- Argo CD inside K3s. Change-source coverage uses WireMock.
- Jazzer. Parser fuzzing uses jqwik generators.
- PIT mutation testing.
- A merged unit-plus-e2e JaCoCo report. The e2e server JVMs are not started with the JaCoCo agent.
- bge-m3 and e5 ranking of the mixed-language notes. The scenario3 knowledge-base check uses hash embeddings and Chinese/English aliases.
- Inbound webhook delivery. The fixtures are present, and the product does not accept webhooks in 0.4.
- Postgres `forget_user_data` and `purge_expired_audit`. The append-only trigger rejects those updates; the scenario3 compliance check uses SQLite.
