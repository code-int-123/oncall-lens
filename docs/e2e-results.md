# oncall-lens e2e results

- Date: 2027-01-02 01:09 UTC
- Commit: `705023686f44c86d5c2544ec9211205404436fdb`
- Branch: `main`
- Environment: Linux 6.12.120+, openjdk version "21.0.13.1" 2026-11-17
- Runtime: 670s
- Result: PASS
- Totals: 367 passed, 0 failed, 0 skipped, 367 tests

## Per-area results

| Area | Passed | Failed | Skipped |
| --- | ---: | ---: | ---: |
| change-source WireMock | 1 | 0 | 0 |
| concurrency | 1 | 0 | 0 |
| config errors | 3 | 0 | 0 |
| connector WireMock | 60 | 0 | 0 |
| MCP tools | 130 | 0 | 0 |
| embedding WireMock | 10 | 0 | 0 |
| golden report | 1 | 0 | 0 |
| GoldenReportNormalizerTest | 1 | 0 | 0 |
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
| scenario4 | 4 | 0 | 0 |
| scenario4 game day | 4 | 0 | 0 |
| scenario5 | 22 | 0 | 0 |
| scenario6 | 14 | 0 | 0 |
| scenario library | 27 | 0 | 0 |
| scenario security | 2 | 0 | 0 |
| security matrix | 6 | 0 | 0 |
| stdio MCP | 6 | 0 | 0 |
| v0.6 console bot postmortem | 4 | 0 | 0 |
| scenario2 contracts | 6 | 0 | 0 |

## Cases

| Test | Status | Time (s) |
| --- | --- | ---: |
| `io.oncalllens.e2e.ChangeSourceWireMockE2eTest#githubArgoCloudTrailAndAzureChangesAppearInWhatChanged` | passed | 8.07 |
| `io.oncalllens.e2e.ConcurrencyE2eTest#parallelHttpToolCallsSucceed` | passed | 1.27 |
| `io.oncalllens.e2e.ConfigErrorE2eTest#invalidYamlFailsStartupWithAClearError` | passed | 2.22 |
| `io.oncalllens.e2e.ConfigErrorE2eTest#unknownConnectorFailsStartupWithAClearError` | passed | 1.53 |
| `io.oncalllens.e2e.ConfigErrorE2eTest#missingSecretsFailStartupWithAClearError` | passed | 1.20 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#authFailure(Case)[6]` | passed | 8.42 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#pagination(Case)[10]` | passed | 4.65 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#malformedJson(Case)[1]` | passed | 3.11 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#malformedJson(Case)[2]` | passed | 2.97 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#malformedJson(Case)[3]` | passed | 3.38 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#malformedJson(Case)[4]` | passed | 4.68 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#malformedJson(Case)[5]` | passed | 3.15 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#malformedJson(Case)[6]` | passed | 5.91 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#malformedJson(Case)[7]` | passed | 5.30 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#malformedJson(Case)[8]` | passed | 5.71 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#malformedJson(Case)[9]` | passed | 4.84 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#malformedJson(Case)[10]` | passed | 4.30 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#happyPath(Case)[1]` | passed | 13.25 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#happyPath(Case)[2]` | passed | 12.52 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#happyPath(Case)[3]` | passed | 13.14 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#happyPath(Case)[4]` | passed | 12.42 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#happyPath(Case)[5]` | passed | 9.21 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#happyPath(Case)[6]` | passed | 6.20 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#happyPath(Case)[7]` | passed | 5.80 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#happyPath(Case)[8]` | passed | 6.01 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#happyPath(Case)[9]` | passed | 6.51 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#happyPath(Case)[10]` | passed | 5.33 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#emptyResults(Case)[4]` | passed | 10.13 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#pagination(Case)[1]` | passed | 9.85 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#emptyResults(Case)[10]` | passed | 9.13 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#pagination(Case)[2]` | passed | 10.44 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#pagination(Case)[3]` | passed | 9.00 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#pagination(Case)[4]` | passed | 8.09 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#rateLimitHonorsRetryAfter(Case)[9]` | passed | 5.90 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#rateLimitHonorsRetryAfter(Case)[10]` | passed | 8.62 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#authFailure(Case)[1]` | passed | 6.12 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#authFailure(Case)[2]` | passed | 5.96 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#authFailure(Case)[3]` | passed | 6.16 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#authFailure(Case)[4]` | passed | 8.14 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#emptyResults(Case)[1]` | passed | 5.82 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#emptyResults(Case)[2]` | passed | 5.37 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#emptyResults(Case)[7]` | passed | 12.93 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#emptyResults(Case)[8]` | passed | 8.12 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#emptyResults(Case)[9]` | passed | 8.44 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#pagination(Case)[5]` | passed | 7.53 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#pagination(Case)[6]` | passed | 8.11 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#pagination(Case)[7]` | passed | 10.00 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#pagination(Case)[8]` | passed | 7.60 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#pagination(Case)[9]` | passed | 8.61 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#emptyResults(Case)[5]` | passed | 12.64 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#emptyResults(Case)[6]` | passed | 16.42 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#authFailure(Case)[7]` | passed | 11.45 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#authFailure(Case)[8]` | passed | 8.73 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#authFailure(Case)[9]` | passed | 6.06 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#authFailure(Case)[10]` | passed | 3.69 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#rateLimitHonorsRetryAfter(Case)[1]` | passed | 4.12 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#rateLimitHonorsRetryAfter(Case)[2]` | passed | 4.09 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#rateLimitHonorsRetryAfter(Case)[3]` | passed | 4.06 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#rateLimitHonorsRetryAfter(Case)[4]` | passed | 3.42 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#rateLimitHonorsRetryAfter(Case)[5]` | passed | 4.18 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#rateLimitHonorsRetryAfter(Case)[6]` | passed | 3.89 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#rateLimitHonorsRetryAfter(Case)[7]` | passed | 4.82 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#rateLimitHonorsRetryAfter(Case)[8]` | passed | 5.78 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#emptyResults(Case)[3]` | passed | 7.30 |
| `io.oncalllens.e2e.ConnectorWireMockE2eTest#authFailure(Case)[5]` | passed | 7.14 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioHappyPath(String)[1]` | passed | 0.46 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioHappyPath(String)[2]` | passed | 0.16 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioHappyPath(String)[3]` | passed | 0.18 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioHappyPath(String)[4]` | passed | 0.11 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioHappyPath(String)[5]` | passed | 0.14 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioHappyPath(String)[6]` | passed | 0.17 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioHappyPath(String)[7]` | passed | 0.11 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioHappyPath(String)[8]` | passed | 0.06 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioHappyPath(String)[9]` | passed | 0.03 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioHappyPath(String)[10]` | passed | 0.04 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioHappyPath(String)[11]` | passed | 0.06 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioHappyPath(String)[12]` | passed | 0.02 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioHappyPath(String)[13]` | passed | 0.04 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioHappyPath(String)[14]` | passed | 0.27 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioHappyPath(String)[15]` | passed | 0.04 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioHappyPath(String)[16]` | passed | 0.09 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioHappyPath(String)[17]` | passed | 0.07 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioHappyPath(String)[18]` | passed | 0.59 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioHappyPath(String)[19]` | passed | 0.04 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioHappyPath(String)[20]` | passed | 0.05 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioHappyPath(String)[21]` | passed | 0.02 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioHappyPath(String)[22]` | passed | 0.06 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioHappyPath(String)[23]` | passed | 0.14 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioHappyPath(String)[24]` | passed | 0.53 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioHappyPath(String)[25]` | passed | 0.05 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioHappyPath(String)[26]` | passed | 0.04 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioHappyPath(String)[27]` | passed | 0.07 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioHappyPath(String)[28]` | passed | 0.06 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioHappyPath(String)[29]` | passed | 0.09 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioHappyPath(String)[30]` | passed | 0.10 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioHappyPath(String)[31]` | passed | 0.25 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioHappyPath(String)[32]` | passed | 0.22 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpHappyPath(String)[1]` | passed | 0.34 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpHappyPath(String)[2]` | passed | 0.26 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpHappyPath(String)[3]` | passed | 0.14 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpHappyPath(String)[4]` | passed | 0.07 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpHappyPath(String)[5]` | passed | 0.08 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpHappyPath(String)[6]` | passed | 0.12 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpHappyPath(String)[7]` | passed | 0.05 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpHappyPath(String)[8]` | passed | 0.03 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpHappyPath(String)[9]` | passed | 0.06 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpHappyPath(String)[10]` | passed | 0.07 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpHappyPath(String)[11]` | passed | 0.08 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpHappyPath(String)[12]` | passed | 0.09 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpHappyPath(String)[13]` | passed | 0.08 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpHappyPath(String)[14]` | passed | 0.35 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpHappyPath(String)[15]` | passed | 0.15 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpHappyPath(String)[16]` | passed | 0.09 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpHappyPath(String)[17]` | passed | 0.07 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpHappyPath(String)[18]` | passed | 0.55 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpHappyPath(String)[19]` | passed | 0.07 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpHappyPath(String)[20]` | passed | 0.08 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpHappyPath(String)[21]` | passed | 0.07 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpHappyPath(String)[22]` | passed | 0.13 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpHappyPath(String)[23]` | passed | 0.43 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpHappyPath(String)[24]` | passed | 0.74 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpHappyPath(String)[25]` | passed | 0.10 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpHappyPath(String)[26]` | passed | 0.08 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpHappyPath(String)[27]` | passed | 0.07 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpHappyPath(String)[28]` | passed | 0.10 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpHappyPath(String)[29]` | passed | 0.08 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpHappyPath(String)[30]` | passed | 0.09 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpHappyPath(String)[31]` | passed | 0.17 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpHappyPath(String)[32]` | passed | 0.21 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioErrorPath(String)[1]` | passed | 0.05 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioErrorPath(String)[2]` | passed | 0.10 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioErrorPath(String)[3]` | passed | 0.05 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioErrorPath(String)[4]` | passed | 0.03 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioErrorPath(String)[5]` | passed | 0.04 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioErrorPath(String)[6]` | passed | 0.02 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioErrorPath(String)[7]` | passed | 0.04 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioErrorPath(String)[8]` | passed | 0.03 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioErrorPath(String)[9]` | passed | 0.03 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioErrorPath(String)[10]` | passed | 0.03 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioErrorPath(String)[11]` | passed | 0.02 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioErrorPath(String)[12]` | passed | 0.03 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioErrorPath(String)[13]` | passed | 0.04 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioErrorPath(String)[14]` | passed | 0.07 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioErrorPath(String)[15]` | passed | 0.04 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioErrorPath(String)[16]` | passed | 0.02 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioErrorPath(String)[17]` | passed | 0.11 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioErrorPath(String)[18]` | passed | 0.06 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioErrorPath(String)[19]` | passed | 0.04 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioErrorPath(String)[20]` | passed | 0.06 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioErrorPath(String)[21]` | passed | 0.01 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioErrorPath(String)[22]` | passed | 0.03 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioErrorPath(String)[23]` | passed | 0.02 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioErrorPath(String)[24]` | passed | 0.03 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioErrorPath(String)[25]` | passed | 0.05 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioErrorPath(String)[26]` | passed | 0.02 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioErrorPath(String)[27]` | passed | 0.03 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioErrorPath(String)[28]` | passed | 0.02 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioErrorPath(String)[29]` | passed | 0.01 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioErrorPath(String)[30]` | passed | 0.05 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioErrorPath(String)[31]` | passed | 0.06 |
| `io.oncalllens.e2e.DemoToolsE2eTest#stdioErrorPath(String)[32]` | passed | 0.03 |
| `io.oncalllens.e2e.DemoToolsE2eTest#reportsRenderMarkdownJsonAndCustomTemplate` | passed | 12.58 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpErrorPath(String)[1]` | passed | 0.09 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpErrorPath(String)[2]` | passed | 0.08 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpErrorPath(String)[3]` | passed | 0.08 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpErrorPath(String)[4]` | passed | 0.09 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpErrorPath(String)[5]` | passed | 0.04 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpErrorPath(String)[6]` | passed | 0.07 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpErrorPath(String)[7]` | passed | 0.06 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpErrorPath(String)[8]` | passed | 0.06 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpErrorPath(String)[9]` | passed | 0.05 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpErrorPath(String)[10]` | passed | 0.03 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpErrorPath(String)[11]` | passed | 0.03 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpErrorPath(String)[12]` | passed | 0.03 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpErrorPath(String)[13]` | passed | 0.01 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpErrorPath(String)[14]` | passed | 0.02 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpErrorPath(String)[15]` | passed | 0.04 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpErrorPath(String)[16]` | passed | 0.02 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpErrorPath(String)[17]` | passed | 0.06 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpErrorPath(String)[18]` | passed | 0.04 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpErrorPath(String)[19]` | passed | 0.04 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpErrorPath(String)[20]` | passed | 0.05 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpErrorPath(String)[21]` | passed | 0.03 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpErrorPath(String)[22]` | passed | 0.01 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpErrorPath(String)[23]` | passed | 0.01 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpErrorPath(String)[24]` | passed | 0.02 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpErrorPath(String)[25]` | passed | 0.01 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpErrorPath(String)[26]` | passed | 0.02 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpErrorPath(String)[27]` | passed | 0.04 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpErrorPath(String)[28]` | passed | 0.02 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpErrorPath(String)[29]` | passed | 0.02 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpErrorPath(String)[30]` | passed | 0.02 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpErrorPath(String)[31]` | passed | 0.05 |
| `io.oncalllens.e2e.DemoToolsE2eTest#httpErrorPath(String)[32]` | passed | 0.03 |
| `io.oncalllens.e2e.DemoToolsE2eTest#writeToolsHappyAndErrorOnStdioAndHttp` | passed | 1.15 |
| `io.oncalllens.e2e.EmbeddingWireMockE2eTest#embeddingHttpContract(String, String, String)[1]` | passed | 12.40 |
| `io.oncalllens.e2e.EmbeddingWireMockE2eTest#embeddingHttpContract(String, String, String)[2]` | passed | 13.16 |
| `io.oncalllens.e2e.EmbeddingWireMockE2eTest#embeddingHttpContract(String, String, String)[3]` | passed | 13.69 |
| `io.oncalllens.e2e.EmbeddingWireMockE2eTest#embeddingHttpContract(String, String, String)[4]` | passed | 13.52 |
| `io.oncalllens.e2e.EmbeddingWireMockE2eTest#embeddingHttpContract(String, String, String)[5]` | passed | 7.95 |
| `io.oncalllens.e2e.EmbeddingWireMockE2eTest#embeddingHttpContract(String, String, String)[6]` | passed | 6.20 |
| `io.oncalllens.e2e.EmbeddingWireMockE2eTest#embeddingHttpContract(String, String, String)[7]` | passed | 5.92 |
| `io.oncalllens.e2e.EmbeddingWireMockE2eTest#embeddingHttpContract(String, String, String)[8]` | passed | 5.62 |
| `io.oncalllens.e2e.EmbeddingWireMockE2eTest#embeddingHttpContract(String, String, String)[9]` | passed | 5.98 |
| `io.oncalllens.e2e.EmbeddingWireMockE2eTest#embeddingHttpContract(String, String, String)[10]` | passed | 5.41 |
| `io.oncalllens.e2e.GoldenReportE2eTest#incidentReportMatchesNormalisedSnapshot` | passed | 3.73 |
| `io.oncalllens.e2e.GoldenReportNormalizerTest#pathsScoresAndSourceOrderDoNotDependOnTheCheckout` | passed | 0.05 |
| `io.oncalllens.e2e.HttpMcpE2eTest#keycloakTokenIsAcceptedAndBadTokenIsRejected` | passed | 1.42 |
| `io.oncalllens.e2e.HttpMcpE2eTest#auditRowsAreWrittenToPostgres` | passed | 0.17 |
| `io.oncalllens.e2e.HttpMcpE2eTest#teamKbAclHidesSreNotesFromPayments` | passed | 0.34 |
| `io.oncalllens.e2e.HttpMcpE2eTest#piiIsRedactedOnHttp` | passed | 0.37 |
| `io.oncalllens.e2e.HttpMcpE2eTest#writeToolStaysPendingUntilAnotherUserApproves` | passed | 0.51 |
| `io.oncalllens.e2e.IsolatedBackendsE2eTest#jaegerSearchAndGetTrace` | passed | 6.07 |
| `io.oncalllens.e2e.IsolatedBackendsE2eTest#tempoSearchAndGetTrace` | passed | 26.82 |
| `io.oncalllens.e2e.IsolatedBackendsE2eTest#influxFluxQuery` | passed | 8.18 |
| `io.oncalllens.e2e.IsolatedBackendsE2eTest#victoriaMetricsSpeaksPromql` | passed | 15.34 |
| `io.oncalllens.e2e.IsolatedBackendsE2eTest#prometheusInstantRangeLabelsAndAnomalies` | passed | 16.56 |
| `io.oncalllens.e2e.IsolatedBackendsE2eTest#lokiLogsThroughGrafana` | passed | 27.98 |
| `io.oncalllens.e2e.IsolatedBackendsE2eTest#openSearchMetricsAndLogs` | passed | 28.15 |
| `io.oncalllens.e2e.KeycloakExtrasE2eTest#expiredTokenIsRejected` | passed | 23.25 |
| `io.oncalllens.e2e.KeycloakExtrasE2eTest#wrongAudienceIsRejected` | passed | 17.41 |
| `io.oncalllens.e2e.KeycloakExtrasE2eTest#wrongIssuerIsRejected` | passed | 24.00 |
| `io.oncalllens.e2e.KubernetesE2eTest#whatChangedSeesRolloutEventsAndOomKills` | passed | 1.10 |
| `io.oncalllens.e2e.OllamaE2eTest#ollamaEmbedsAndRetrievesKnowledge` | passed | 16.46 |
| `io.oncalllens.e2e.PluginE2eTest#pluginWriteGoesThroughApproval` | passed | 12.01 |
| `io.oncalllens.e2e.PluginE2eTest#mcpProxyConnectorReadsRemoteDemoServer` | passed | 32.51 |
| `io.oncalllens.e2e.PluginE2eTest#javaPluginJarLoadsFromPluginsDir` | passed | 8.22 |
| `io.oncalllens.e2e.PluginE2eTest#checksumPinRejectsTamperedJar` | passed | 3.60 |
| `io.oncalllens.e2e.PluginE2eTest#yamlConnectorReadsWireMock` | passed | 7.54 |
| `io.oncalllens.e2e.PostgresAuditE2eTest#postgresAuditIsAppendOnlyAndAcceptsConcurrentWrites` | passed | 16.91 |
| `io.oncalllens.e2e.ResilienceE2eTest#timeoutSurfacesPartialConnectorError` | passed | 6.24 |
| `io.oncalllens.e2e.ResilienceE2eTest#latencyStillReturnsAlerts` | passed | 6.01 |
| `io.oncalllens.e2e.ResilienceE2eTest#connectionResetSurfacesPartialConnectorError` | passed | 8.57 |
| `io.oncalllens.e2e.Scenario2E2eTest#unknownToolAndBadArgumentsReturnErrors` | passed | 8.64 |
| `io.oncalllens.e2e.Scenario2E2eTest#largeDemoReportStaysWithinAResponse` | passed | 12.18 |
| `io.oncalllens.e2e.Scenario2E2eTest#vendorQuirksDoNotCrashAlertListing` | passed | 51.23 |
| `io.oncalllens.e2e.Scenario2E2eTest#readOnlyDataDirFailsStartupClearly` | passed | 2.25 |
| `io.oncalllens.e2e.Scenario2E2eTest#gzipAndRateLimitHeadersAreAccepted` | passed | 6.19 |
| `io.oncalllens.e2e.Scenario2E2eTest#concurrentApprovalsApplyAWriteOnce` | passed | 7.38 |
| `io.oncalllens.e2e.Scenario2E2eTest#malformedJsonRpcDoesNotKillTheNextCall` | passed | 2.60 |
| `io.oncalllens.e2e.Scenario2E2eTest#gracefulShutdownWaitsForTheProcessToExit` | passed | 7.24 |
| `io.oncalllens.e2e.Scenario2E2eTest#timelineTruncatesALargeAlertWindow` | passed | 11.14 |
| `io.oncalllens.e2e.Scenario2E2eTest#ipv6EndpointAndDnsFailureAreHandled` | passed | 12.72 |
| `io.oncalllens.e2e.Scenario2E2eTest#tlsFailuresStaySafeAndACustomCaIsTrusted` | passed | 16.81 |
| `io.oncalllens.e2e.Scenario2E2eTest#configChangesRequireARestart` | passed | 8.65 |
| `io.oncalllens.e2e.Scenario2E2eTest#mixedLanguageKnowledgeBaseReturnsTheMatchingNote` | passed | 10.34 |
| `io.oncalllens.e2e.Scenario2E2eTest#httpProxyAndNoProxyAreHonoured` | passed | 14.38 |
| `io.oncalllens.e2e.Scenario2E2eTest#seededSecretsStayOutOfToolErrors` | passed | 6.59 |
| `io.oncalllens.e2e.Scenario2E2eTest#lowHeapStillServesDemoCalls` | passed | 5.22 |
| `io.oncalllens.e2e.Scenario2E2eTest#hostnameMismatchAndExpiredCertFailClosed` | passed | 11.05 |
| `io.oncalllens.e2e.Scenario2E2eTest#oldAndFutureTimestampsDoNotCrashTheReport` | passed | 7.61 |
| `io.oncalllens.e2e.Scenario2E2eTest#manyHttpClientsAndADisconnectLeaveTheServerUsable` | passed | 7.45 |
| `io.oncalllens.e2e.Scenario2E2eTest#kubernetesPartialDenialStillReturnsReadableResources` | passed | 9.98 |
| `io.oncalllens.e2e.Scenario2E2eTest#olderProtocolVersionStillInitializes` | passed | 2.90 |
| `io.oncalllens.e2e.Scenario2GapsE2eTest#pluginSeesOnlyItsOwnConfig` | passed | 13.39 |
| `io.oncalllens.e2e.Scenario2GapsE2eTest#approveAndExpireTogetherDoNotApplyTheWrite` | passed | 10.47 |
| `io.oncalllens.e2e.Scenario2GapsE2eTest#version030DataDirOpensUnder040` | passed | 4.99 |
| `io.oncalllens.e2e.Scenario2GapsE2eTest#loopingPagerDutyPageStops` | passed | 9.04 |
| `io.oncalllens.e2e.Scenario2GapsE2eTest#cancelledCallLeavesTheSessionUsable` | passed | 11.58 |
| `io.oncalllens.e2e.Scenario2GapsE2eTest#onePartitionedConnectorDoesNotHideTheHealthyOne` | passed | 23.81 |
| `io.oncalllens.e2e.Scenario2GapsE2eTest#sqliteAuditTamperIsVisibleAndDocumented` | passed | 8.70 |
| `io.oncalllens.e2e.Scenario2GapsE2eTest#fullDataDirFailsClearly` | passed | 3.06 |
| `io.oncalllens.e2e.Scenario2GapsE2eTest#rateLimitResetHeaderIsHonoured` | passed | 19.65 |
| `io.oncalllens.e2e.Scenario3E2eTest#publicOutagePatternsProduceASensibleReport` | passed | 47.80 |
| `io.oncalllens.e2e.Scenario3E2eTest#maintenanceHandoffSlackTicketsAndFlagsAreHandled` | passed | 12.50 |
| `io.oncalllens.e2e.Scenario3E2eTest#recurringAndReopenedIncidentsStayLinked` | passed | 7.30 |
| `io.oncalllens.e2e.Scenario3E2eTest#slowBurnAndCascadeAndRetryAreVisibleInTheReport` | passed | 8.73 |
| `io.oncalllens.e2e.Scenario3E2eTest#noisyAlertsDoNotHideTheRealIncident` | passed | 10.33 |
| `io.oncalllens.e2e.Scenario3E2eTest#knowledgeBasePrefersNewerDocsAndReadsAwkwardPdfs` | passed | 10.55 |
| `io.oncalllens.e2e.Scenario3E2eTest#coincidentalDeployIsNotRankedAbovePoolEvidence` | passed | 8.29 |
| `io.oncalllens.e2e.Scenario3E2eTest#reportsComplianceAndClientMisbehaviour` | passed | 8.50 |
| `io.oncalllens.e2e.Scenario3E2eTest#webhookFixturesCoverReplayOrderingAndSignatures` | passed | 0.00 |
| `io.oncalllens.e2e.Scenario4E2eTest#topologyCycleAndPastTimestampStayBounded` | passed | 0.61 |
| `io.oncalllens.e2e.Scenario4E2eTest#webhookStormInvestigatesOnceAndReportNamesTheCause` | passed | 1.83 |
| `io.oncalllens.e2e.Scenario4E2eTest#badSignatureIsRejectedAndUnsignedIsRejected` | passed | 0.04 |
| `io.oncalllens.e2e.Scenario4E2eTest#investigateWithoutLlmStaysDeterministicAndDoesNotWrite` | passed | 0.93 |
| `io.oncalllens.e2e.Scenario4GameDayE2eTest#unknownCauseGameDayStillPublishesAfterApproval` | passed | 3.15 |
| `io.oncalllens.e2e.Scenario4GameDayE2eTest#checkoutRedisGameDayGoesFromWebhookToApprovedReport` | passed | 1.96 |
| `io.oncalllens.e2e.Scenario4GameDayE2eTest#certRotationGameDayNamesTheCauseAndPostsAfterApproval` | passed | 2.55 |
| `io.oncalllens.e2e.Scenario4GameDayE2eTest#kafkaLagGameDayKeepsBlastRadiusAndSimilarIncident` | passed | 1.33 |
| `io.oncalllens.e2e.Scenario5E2eTest#unknownWhenNoOperationalSignal` | passed | 0.45 |
| `io.oncalllens.e2e.Scenario5E2eTest#seededFailureRanksBlastRadiusAndReport(String, String, String, String, String)[1]` | passed | 0.27 |
| `io.oncalllens.e2e.Scenario5E2eTest#seededFailureRanksBlastRadiusAndReport(String, String, String, String, String)[2]` | passed | 0.14 |
| `io.oncalllens.e2e.Scenario5E2eTest#seededFailureRanksBlastRadiusAndReport(String, String, String, String, String)[3]` | passed | 0.14 |
| `io.oncalllens.e2e.Scenario5E2eTest#seededFailureRanksBlastRadiusAndReport(String, String, String, String, String)[4]` | passed | 0.13 |
| `io.oncalllens.e2e.Scenario5E2eTest#seededFailureRanksBlastRadiusAndReport(String, String, String, String, String)[5]` | passed | 0.11 |
| `io.oncalllens.e2e.Scenario5E2eTest#seededFailureRanksBlastRadiusAndReport(String, String, String, String, String)[6]` | passed | 0.11 |
| `io.oncalllens.e2e.Scenario5E2eTest#seededFailureRanksBlastRadiusAndReport(String, String, String, String, String)[7]` | passed | 0.09 |
| `io.oncalllens.e2e.Scenario5E2eTest#seededFailureRanksBlastRadiusAndReport(String, String, String, String, String)[8]` | passed | 0.10 |
| `io.oncalllens.e2e.Scenario5E2eTest#seededFailureRanksBlastRadiusAndReport(String, String, String, String, String)[9]` | passed | 0.09 |
| `io.oncalllens.e2e.Scenario5E2eTest#seededFailureRanksBlastRadiusAndReport(String, String, String, String, String)[10]` | passed | 0.08 |
| `io.oncalllens.e2e.Scenario5E2eTest#seededFailureRanksBlastRadiusAndReport(String, String, String, String, String)[11]` | passed | 0.10 |
| `io.oncalllens.e2e.Scenario5E2eTest#seededFailureRanksBlastRadiusAndReport(String, String, String, String, String)[12]` | passed | 0.09 |
| `io.oncalllens.e2e.Scenario5E2eTest#seededFailureRanksBlastRadiusAndReport(String, String, String, String, String)[13]` | passed | 0.09 |
| `io.oncalllens.e2e.Scenario5E2eTest#seededFailureRanksBlastRadiusAndReport(String, String, String, String, String)[14]` | passed | 0.07 |
| `io.oncalllens.e2e.Scenario5E2eTest#seededFailureRanksBlastRadiusAndReport(String, String, String, String, String)[15]` | passed | 0.07 |
| `io.oncalllens.e2e.Scenario5E2eTest#seededFailureRanksBlastRadiusAndReport(String, String, String, String, String)[16]` | passed | 0.07 |
| `io.oncalllens.e2e.Scenario5E2eTest#seededFailureRanksBlastRadiusAndReport(String, String, String, String, String)[17]` | passed | 0.08 |
| `io.oncalllens.e2e.Scenario5E2eTest#seededFailureRanksBlastRadiusAndReport(String, String, String, String, String)[18]` | passed | 0.07 |
| `io.oncalllens.e2e.Scenario5E2eTest#seededFailureRanksBlastRadiusAndReport(String, String, String, String, String)[19]` | passed | 0.07 |
| `io.oncalllens.e2e.Scenario5E2eTest#seededFailureRanksBlastRadiusAndReport(String, String, String, String, String)[20]` | passed | 0.07 |
| `io.oncalllens.e2e.Scenario5E2eTest#seededFailureRanksBlastRadiusAndReport(String, String, String, String, String)[21]` | passed | 0.08 |
| `io.oncalllens.e2e.Scenario6E2eTest#unknownWhenNoOperationalSignal` | passed | 0.56 |
| `io.oncalllens.e2e.Scenario6E2eTest#cjkTicketTextFindsTheIndexedIncident` | passed | 0.07 |
| `io.oncalllens.e2e.Scenario6E2eTest#downstreamDependencyAlertIsKeptAndNeighbourIncidentIsDropped` | passed | 0.12 |
| `io.oncalllens.e2e.Scenario6E2eTest#concurrentWebhooksForTwoIncidentsStaySeparate` | passed | 0.09 |
| `io.oncalllens.e2e.Scenario6E2eTest#rateLimitThenSuccessStillCorrelates` | passed | 0.06 |
| `io.oncalllens.e2e.Scenario6E2eTest#reportRedactsContactAndFinanceIdentifiers` | passed | 0.27 |
| `io.oncalllens.e2e.Scenario6E2eTest#redHerringDeployDoesNotReplaceTheReferenceDataCause` | passed | 0.10 |
| `io.oncalllens.e2e.Scenario6E2eTest#financeAndCascadeCasesNameTheCause(String, String, String, String, String)[1]` | passed | 0.16 |
| `io.oncalllens.e2e.Scenario6E2eTest#financeAndCascadeCasesNameTheCause(String, String, String, String, String)[2]` | passed | 0.14 |
| `io.oncalllens.e2e.Scenario6E2eTest#financeAndCascadeCasesNameTheCause(String, String, String, String, String)[3]` | passed | 0.10 |
| `io.oncalllens.e2e.Scenario6E2eTest#financeAndCascadeCasesNameTheCause(String, String, String, String, String)[4]` | passed | 0.11 |
| `io.oncalllens.e2e.Scenario6E2eTest#financeAndCascadeCasesNameTheCause(String, String, String, String, String)[5]` | passed | 0.10 |
| `io.oncalllens.e2e.Scenario6E2eTest#financeAndCascadeCasesNameTheCause(String, String, String, String, String)[6]` | passed | 0.09 |
| `io.oncalllens.e2e.Scenario6E2eTest#tamperedWebhookIsRejectedAndReplayDoesNotStartASecondInvestigation` | passed | 0.02 |
| `io.oncalllens.e2e.ScenarioLibraryE2eTest#pluginThrowHangAndHugePayloadStayContained` | passed | 43.96 |
| `io.oncalllens.e2e.ScenarioLibraryE2eTest#slowSourceTimesOutAndReportContinues` | passed | 7.35 |
| `io.oncalllens.e2e.ScenarioLibraryE2eTest#timeZonesDstSkewAndOutOfOrderEvents` | passed | 21.43 |
| `io.oncalllens.e2e.ScenarioLibraryE2eTest#dbConnectionPoolExhaustion` | passed | 7.87 |
| `io.oncalllens.e2e.ScenarioLibraryE2eTest#nullMissingAndVeryLongFields` | passed | 21.11 |
| `io.oncalllens.e2e.ScenarioLibraryE2eTest#incidentWithNoRootCauseSaysUnknown` | passed | 8.40 |
| `io.oncalllens.e2e.ScenarioLibraryE2eTest#certificateExpiry` | passed | 9.81 |
| `io.oncalllens.e2e.ScenarioLibraryE2eTest#configChangeFromCloudAuditLog` | passed | 7.25 |
| `io.oncalllens.e2e.ScenarioLibraryE2eTest#unusualPiiFormatsAreRedacted` | passed | 2.68 |
| `io.oncalllens.e2e.ScenarioLibraryE2eTest#prometheusNanAndInfDoNotBreakAnomalyDetection` | passed | 3.45 |
| `io.oncalllens.e2e.ScenarioLibraryE2eTest#partialOutageStillProducesReportAndMarksMissingSource` | passed | 2.75 |
| `io.oncalllens.e2e.ScenarioLibraryE2eTest#badDeployCausesLatencySpike` | passed | 3.06 |
| `io.oncalllens.e2e.ScenarioLibraryE2eTest#expiredOauthRefreshFailureIsMarkedMissing` | passed | 2.85 |
| `io.oncalllens.e2e.ScenarioLibraryE2eTest#unicodeTicketsSlackAndKnowledgeBase` | passed | 10.47 |
| `io.oncalllens.e2e.ScenarioLibraryE2eTest#pathTraversalInTemplatesDirIsRejected` | passed | 2.65 |
| `io.oncalllens.e2e.ScenarioLibraryE2eTest#noisyNeighbourCpuThrottle` | passed | 3.29 |
| `io.oncalllens.e2e.ScenarioLibraryE2eTest#restartKeepsPersistedKnowledgeBase` | passed | 4.68 |
| `io.oncalllens.e2e.ScenarioLibraryE2eTest#rateLimitStormDoesNotBlockTheReport` | passed | 4.98 |
| `io.oncalllens.e2e.ScenarioLibraryE2eTest#emptySourcesStillProduceAReport` | passed | 2.84 |
| `io.oncalllens.e2e.ScenarioLibraryE2eTest#postgresRestartMidRun` | passed | 3.72 |
| `io.oncalllens.e2e.ScenarioLibraryE2eTest#dependencyOutageUpstream5xx` | passed | 3.33 |
| `io.oncalllens.e2e.ScenarioLibraryE2eTest#promptInjectionIsTreatedAsData` | passed | 6.07 |
| `io.oncalllens.e2e.ScenarioLibraryE2eTest#memoryLeakOomKillLoop` | passed | 3.60 |
| `io.oncalllens.e2e.ScenarioLibraryE2eTest#hugeAlertVolumePaginates` | passed | 110.50 |
| `io.oncalllens.e2e.ScenarioLibraryE2eTest#duplicateAlertsAcrossPagerDutyAndOpsgenieAreDeduped` | passed | 6.18 |
| `io.oncalllens.e2e.ScenarioLibraryE2eTest#overlappingIncidentsDoNotCrossContaminate` | passed | 6.59 |
| `io.oncalllens.e2e.ScenarioLibraryE2eTest#flappingAlert` | passed | 5.71 |
| `io.oncalllens.e2e.ScenarioSecurityE2eTest#algNoneHs256WrongKidAndExpiredTokensAreRejected` | passed | 0.40 |
| `io.oncalllens.e2e.ScenarioSecurityE2eTest#aclHidesSreSnippetsFromPaymentsSearchAndReport` | passed | 1.29 |
| `io.oncalllens.e2e.SecurityMatrixE2eTest#expiredApprovalIsRejected` | passed | 77.51 |
| `io.oncalllens.e2e.SecurityMatrixE2eTest#auditLogRecordsToolUserAndStatus` | passed | 0.30 |
| `io.oncalllens.e2e.SecurityMatrixE2eTest#aclHidesSreNotesFromPaymentsTeam` | passed | 0.15 |
| `io.oncalllens.e2e.SecurityMatrixE2eTest#sameUserCannotApproveWhenSelfApproveIsOff` | passed | 1.71 |
| `io.oncalllens.e2e.SecurityMatrixE2eTest#httpRedactsEmailWhenRedactionIsOn` | passed | 0.13 |
| `io.oncalllens.e2e.SecurityMatrixE2eTest#stdioLeavesEmailVisibleWhenRedactionIsOff` | passed | 7.98 |
| `io.oncalllens.e2e.StdioMcpE2eTest#everyReadToolReturnsStackData` | passed | 3.33 |
| `io.oncalllens.e2e.StdioMcpE2eTest#knowledgeBaseReturnsTheRunbook` | passed | 0.03 |
| `io.oncalllens.e2e.StdioMcpE2eTest#listsReadAndWriteTools` | passed | 0.07 |
| `io.oncalllens.e2e.StdioMcpE2eTest#whatChangedFindsTheBadDeploy` | passed | 0.16 |
| `io.oncalllens.e2e.StdioMcpE2eTest#oauthRefreshUsesWireMockTokenEndpoint` | passed | 8.02 |
| `io.oncalllens.e2e.StdioMcpE2eTest#incidentReportTimelineKeepsDeploySpikeAlertAndTicketInOrder` | passed | 1.20 |
| `io.oncalllens.e2e.V060E2eTest#botPostsProgressAnswersFollowUpsAndHonoursStatusUpdates` | passed | 0.66 |
| `io.oncalllens.e2e.V060E2eTest#postmortemTimelineIsReviewableAndMarksUnknowns` | passed | 0.06 |
| `io.oncalllens.e2e.V060E2eTest#oidcProtectsTheConsoleWhenEnabled` | passed | 4.55 |
| `io.oncalllens.e2e.V060E2eTest#consoleListsInvestigationsAndReviewsAReport` | passed | 0.07 |
| `io.oncalllens.e2e.VendorOpenApiContractE2eTest#publishedSpecContainsThePathsWeCall(String, String, List)[1]` | passed | 0.22 |
| `io.oncalllens.e2e.VendorOpenApiContractE2eTest#publishedSpecContainsThePathsWeCall(String, String, List)[2]` | passed | 0.62 |
| `io.oncalllens.e2e.VendorOpenApiContractE2eTest#publishedSpecContainsThePathsWeCall(String, String, List)[3]` | passed | 0.02 |
| `io.oncalllens.e2e.VendorOpenApiContractE2eTest#publishedSpecContainsThePathsWeCall(String, String, List)[4]` | passed | 0.05 |
| `io.oncalllens.e2e.VendorOpenApiContractE2eTest#publishedSpecContainsThePathsWeCall(String, String, List)[5]` | passed | 0.00 |
| `io.oncalllens.e2e.VendorOpenApiContractE2eTest#publishedSpecContainsThePathsWeCall(String, String, List)[6]` | passed | 0.01 |

## Sample generated incident report

```markdown
# Incident report: checkout-api p99 latency above 2s

- Incident id: PINC4821
- Service: checkout-api
- Severity: critical
- Impact: 3 related ticket(s). Linked to PINC4821 after 2.14.0 deploy Blast radius: checkout-api.
- Status: triggered
- Started: 2027-01-02T00:20:00.000000000Z
- Detected: 2027-01-02T00:20:00.000000000Z
- Resolved: unknown
- Window: 2027-01-01T23:32:33.299080980Z to 2027-01-02T01:02:33.299080980Z

## Summary

Correlation for checkout-api: 4 alerts, 2 error groups, 5 log lines, 10 changes, 1 traces, 3 tickets. Recent change: Deploy checkout-api 2.14.0. Top error: RedisTimeoutException: timeout waiting for idle object. Prometheus snapshot via Grafana datasource proxy.

## Timeline

- 2027-01-01T23:58:00.000000000Z [change] Merged PR #214 checkout-api reduce Redis pool (github 214)
- 2027-01-02T00:08:00.000000000Z [change] Argo CD sync of checkout-api revision 2.14.0 (argocd checkout-api-12)
- 2027-01-02T00:08:00.000000000Z [change] Azure Publish checkout-api (Succeeded) on /subscriptions/00000000-0000-0000-0000-000000000001/resourceGroups/lumencart/providers/Microsoft.Web/sites/checkout-api (azure-activity az-2140)
- 2027-01-02T00:08:00.000000000Z [change] CloudTrail UpdateFunctionCode on checkout-api (cloudtrail ct-2140)
- 2027-01-02T00:08:00.000000000Z [change] Deploy checkout-api 2.14.0 (datadog 9001)
- 2027-01-02T00:08:00.000000000Z [change] GitHub deployment of lumencart/checkout-api v2.14.0 to prod: checkout-api 2.14.0 bad deploy (github 501)
- 2027-01-02T00:08:00.000000000Z [change] GitHub release lumencart/checkout-api v2.14.0 checkout-api 2.14.0 (github 77)
- 2027-01-02T00:08:00.000000000Z [change] Actions deploy-checkout-api completed/success on main (github 8801)
- 2027-01-02T00:08:00.000000000Z [change] checkout-api 2.14.0: reduced Redis pool maxTotal from 50 to 8 (servicenow CHG0032140)
- 2027-01-02T00:09:00.000000000Z [change] Argo CD checkout-api sync=Synced health=Degraded (argocd checkout-api-status)
- 2027-01-02T00:20:00.000000000Z [alert] checkout-api error rate above 10 percent (datadog 2201)
- 2027-01-02T00:20:00.000000000Z [alert] checkout-api p99 latency above 2s (pagerduty PINC4821)
- 2027-01-02T00:20:00.000000000Z [alert] checkout-api p99 latency above 2s (servicenow INC0010001)
- 2027-01-02T00:20:00.000000000Z [metric_anomaly] checkout_latency value 2400.0 vs baseline 207.173 (influx checkout_latency)
- 2027-01-02T00:20:00.000000000Z [metric_anomaly] checkout-api value 2400.0 vs baseline 209.615 (opensearch checkout-api)
- 2027-01-02T00:20:00.000000000Z [trigger_log_entry] Triggered through the API (pagerduty PINC4821)
- 2027-01-02T00:20:30.000000000Z [alert] checkout-api timeout rate elevated (opsgenie og-991)
- 2027-01-02T00:23:00.000000000Z [error] RedisTimeoutException in PaymentAuthorizer (datadog 2027-01-02T00:23:00Z:checkout-api)
- 2027-01-02T00:23:00.000000000Z [error] RedisTimeoutException: timeout waiting for idle object (sentry 1842)
- 2027-01-02T00:23:00.000000000Z [log] RedisTimeoutException in PaymentAuthorizer (datadog checkout-api)
- 2027-01-02T00:23:00.000000000Z [log] ERROR RedisTimeoutException: timeout waiting for idle object (grafana checkout-api)
- 2027-01-02T00:23:00.000000000Z [trace] POST /checkout 2400ms (tempo 4bf92f3577b34da6a3ce929d0e0e4736)
- 2027-01-02T00:28:00.000000000Z [ticket] INC: checkout-api latency and payment timeouts (jira JSM-331)
- 2027-01-02T00:28:00.000000000Z [ticket] checkout-api p99 latency above 2s (servicenow INC0010001)
- 2027-01-02T00:29:00.000000000Z [ticket] checkout-api spinner after Pay (zendesk 18421)
- 2027-01-02T00:30:00.000000000Z [chat] alex: PINC4821 firing. checkout-api p99 > 2s after 2.14.0. (chat inc-4821)
- 2027-01-02T00:31:30.000000000Z [chat] sam: Page [redacted-email] and roll back Redis pool. Phone [redacted-phone]. (chat inc-4821)
- 2027-01-02T00:58:00.000000000Z [log] ERROR checkout-api payment authorize failed after 2.14.0 deploy (grafana checkout-api)
- 2027-01-02T01:00:01.560000000Z [log] WARN checkout-api p99 latency 2400ms after Redis pool maxTotal dropped from 50 to 8 (grafana checkout-api)
- 2027-01-02T01:00:01.560000000Z [log] ERROR RedisTimeoutException: timeout waiting for idle object after checkout-api 2.14.0 deploy (grafana checkout-api)
- unknown [note] Investigating Redis pool after 2.14.0 deploy. Reporter [redacted-email] (pagerduty PINC4821)

## Suspected root cause

Regression introduced by Normal CHG0032140

Confidence: 0.68

A change landed shortly before the incident window: checkout-api 2.14.0: reduced Redis pool maxTotal from 50 to 8

These are ranked hypotheses, not confirmed root causes. Confidence is an estimate from overlapping signals and cited sources. Verify each item with the recommended checks before acting.

Evidence:
- change / servicenow: checkout-api 2.14.0: reduced Redis pool maxTotal from 50 to 8 (CHG0032140)
- alert / opsgenie: checkout-api timeout rate elevated (og-991)
- kb / local: checkout-api latency runbook (/agent/repos/tmp-4d04b4c80dd00b59/e2e/kb/checkout-api-latency.md)
- kb / OPS: checkout-api latency runbook (http://localhost:35367/wiki/spaces/OPS/pages/9001)
- kb / local: SRE Redis pool notes (/agent/repos/tmp-4d04b4c80dd00b59/e2e/kb/sre-redis-notes.md)

## Similar past incidents and what fixed them

- unknown

## Knowledge-base matches

- checkout-api latency runbook (local, /agent/repos/tmp-4d04b4c80dd00b59/e2e/kb/checkout-api-latency.md, score 0.537): # checkout-api latency runbook If checkout-api p99 latency jumps after a deploy, inspect the Redis connection pool. The 2.14.0 change reduced `maxTotal` from 50 to 8 and caused `RedisTimeoutException`. Restore the previous pool size, then watch p99 and error rate for fifteen minutes. Contact the payments on-call if authorizations continue to time out.
- checkout-api latency runbook (OPS, http://localhost:35367/wiki/spaces/OPS/pages/9001, score 0.471): Inspect Redis pool wait time and maxTotal after a checkout-api deploy.
- SRE Redis pool notes (local, /agent/repos/tmp-4d04b4c80dd00b59/e2e/kb/sre-redis-notes.md, score 0.36): # SRE Redis pool notes Internal SRE notes for the checkout-api Redis pool. These details stay on the sre team. Rollback maxTotal to 50 and drain waiters before reopening traffic.

## Actions taken

- sam: Page [redacted-email] and roll back Redis pool. Phone [redacted-phone].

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


## RCA accuracy

Named the seeded cause in 29 of 31 scored cases. 2 case(s) correctly stayed unknown.

| Scenario | Expected | Named cause | Unknown | Blast radius | Similar incident |
| --- | --- | --- | --- | --- | --- |
| `S5-UNKNOWN` no operational signal | unknown | no | yes | yes | yes |
| `S5-KAFKA` Kafka consumer lag and rebalance storm | consumer lag | yes | no | yes | yes |
| `S5-BROKER` Kafka broker down with under-replicated partitions | broker | yes | no | yes | yes |
| `S5-LOCK` Postgres deadlock and lock contention | deadlock | yes | no | yes | yes |
| `S5-REPL` Postgres replication lag | replication lag | yes | no | yes | yes |
| `S5-REDIS` Redis evictions after maxmemory | eviction | yes | no | yes | yes |
| `S5-DISK` Disk full on a node no space left | disk full | yes | no | yes | yes |
| `S5-INODE` Inode exhaustion on the node | inode | yes | no | yes | yes |
| `S5-DNS` DNS resolution failure NXDOMAIN | dns | yes | no | yes | yes |
| `S5-LB` Load balancer health-check flapping | health-check | yes | no | yes | yes |
| `S5-CRON` Noisy cron job at 02:00 | cron | yes | no | yes | yes |
| `S5-POOL` Thread-pool exhaustion rejected execution | thread-pool | yes | no | yes | yes |
| `S5-GC` GC pause stop-the-world | gc pause | yes | no | yes | yes |
| `S5-ROT` Cert rotation gone wrong | rotation | yes | no | yes | yes |
| `S5-QUOTA` Cloud quota exceeded | quota | yes | no | yes | yes |
| `S5-HPA` Autoscaling not keeping up | autoscal | yes | no | yes | yes |
| `S5-CDN` CDN edge misconfig | cdn | yes | no | yes | yes |
| `S5-OPEN` Market-open traffic spike | market-open | yes | no | yes | yes |
| `S5-EOD` Delayed end-of-day batch missing its cut-off | end-of-day | yes | no | yes | yes |
| `S5-REF` Reference-data feed arriving late and corrupted | reference-data | yes | no | yes | yes |
| `S5-FIX` FIX session disconnect reconnect loop | fix session | yes | no | yes | yes |
| `S5-SET` Settlement job failed on a bad record | settlement | yes | no | yes | yes |
| `S6-UNKNOWN` no operational signal | unknown | no | yes | yes | yes |
| `S6-DOWN` downstream redis cause via topology | redis | yes | no | yes | yes |
| `S6-RED` red-herring docs deploy | reference-data | yes | no | yes | yes |
| `S6-MDGAP` Market-data feed gap during the open | market-data | yes | no | yes | yes |
| `S6-SETFILE` Settlement file late after the cut-off | settlement | yes | no | yes | yes |
| `S6-EODRUN` End-of-day batch overrun past 18:00 | overrun | yes | no | yes | yes |
| `S6-CERTGW` Certificate expiry on a payment gateway | certificate | yes | no | yes | yes |
| `S6-REFLOAD` Reference-data bad load propagating to pricing | reference-data | yes | no | yes | yes |
| `S6-CASCADE` Kafka consumer lag and rebalance storm | consumer lag | yes | no | yes | yes |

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
| Golden report depended on the checkout path | The snapshot stored absolute knowledge-base paths and exact similarity scores, so CI failed on a different runner directory | Relativise repository paths, replace scores with a placeholder, and sort the sources list | `144c7d5` |
| Generated report left contact details visible | A stdio incident report kept an email and a phone number in the timeline and actions taken | Redact those contact details in generated reports by default, and keep the explicit PII off switch | `144c7d5` |
| Webhook storm started one investigation per delivery | Hundreds of alerts for one incident each used the delivery id as the investigation key | Coalesce on the incident id and start another investigation only after a resolve and a new trigger | `647e3c7` |
| Past topology query recursed into refresh | An empty past snapshot called refresh, which called snapshot again | Refresh only a current empty snapshot | `647e3c7` |
| ConfigLoader service-team maps did not compile | YAML `serviceTeams` used `LinkedHashMap` without an import | Import `LinkedHashMap` | `647e3c7` |
| Blast radius listed dependencies instead of dependents | A shared database outage omitted the services that call it | Return the failed service plus transitive callers | `647e3c7` |
| Similar incidents ignored the stored resolution | Indexing a prior id with no live incident stored only the id, so DNS and quota queries returned earlier same-service incidents | Keep the resolution in the indexed title and symptoms, and rank overlap against that text | `647e3c7` |
| Parallel tests shared one knowledge-base file | A relative `kb.store` path ignored `dataDir`, so concurrent tests wrote the same SQLite metadata and failed the primary key | Resolve a relative store path under `dataDir`, and replace index metadata instead of inserting a duplicate key | `647e3c7` |
| Webhook storm started a second investigation | Alerts that arrived while the first investigation was running were treated as a retrigger and started a follow-up | Keep same-firing deliveries on the in-flight investigation, and start another investigation only after a resolve and a new trigger | `647e3c7` |
| Config restart log missed under parallel e2e | `configChangesRequireARestart` slept two seconds and then read stderr, so a slow JVM start under the full suite missed the restart line | Wait up to 30 seconds for the restart log before stopping the process | `647e3c7` |
| Parallel e2e wrote Surefire cases into the wrong class file | A finished test landed in another class XML, so one suite reported zero tests | Regroup Surefire XML by the testcase classname before the report and the CI upload | `647e3c7` |
| Downstream dependency alert dropped | Correlating checkout-api ignored a Redis alert whose title did not name checkout-api | Include alerts on services the investigated service calls | `2d59576` |
| Same-provider alert storm stayed duplicated | Two PagerDuty copies of the same firing alert both survived dedup | Collapse the same provider, service, and title within 15 minutes | `2d59576` |
| Past clock skew dropped an alert | An alert two minutes before the window start was excluded, while future skew was already allowed | Allow 300 seconds of past skew as well | `2d59576` |
| Europe/London local timestamp failed | `2026-03-29T02:30:00 Europe/London` did not parse | Parse a trailing zone id and a bracketed zone | `2d59576` |
| Report PII missed finance identifiers | UK NI numbers, IBANs, and sort codes stayed visible, and any 13-19 digit string was treated as a card | Redact those identifiers and require a Luhn check before redacting a card | `2d59576` |
| Finance phrases were not named | Market-data feed gap, settlement file late, batch overrun, bad reference-data load, and payment-gateway certificate expiry ranked as generic signals | Add named signals for those phrases | `2d59576` |
| Expired PagerDuty OAuth token stopped the read | A 401 during alert listing failed the investigation even though a refresh token was configured | Force an OAuth refresh and retry the PagerDuty read once | `2d59576` |
| Huge log line entered the correlation unchanged | A 20k character log message was kept in full | Clip correlated log messages at 8,000 characters | `2d59576` |
| Console investigation visible across teams | Opening an investigation returned evidence before the team ACL was checked | Resolve the investigation service and reject callers outside that team | `7050236` |
| Settlement file and bad load ranked as nearby phrases | A late settlement file was named as a failed settlement job, and a bad reference-data load was named as a late feed | Give those phrases their own named causes and check the more specific phrase first | `7050236` |
| Root-cause ranking ignored logs, chat, and tickets | A cause that appeared only in a log or chat line stayed unnamed | Include log, chat, and ticket text in the signal blob | `7050236` |
| Huge alert listing timed out under the full suite | Paging 10,000 alerts took about 110 seconds and the MCP client stopped at 60 seconds | Allow 180 seconds for that listing call | `7050236` |


## Coverage

Unit-test JaCoCo, measured on the main module after `mvn test`. No classes are excluded from the report.

| Scope | Instructions | Branches |
| --- | ---: | ---: |
| Overall | 88.9% | 67.9% |
| io.oncalllens | 76.7% | 60.5% |
| io.oncalllens.analysis | 97.9% | 84.0% |
| io.oncalllens.benchmark | 95.2% | 68.2% |
| io.oncalllens.bot | 90.7% | 57.0% |
| io.oncalllens.change | 87.8% | 60.7% |
| io.oncalllens.config | 91.9% | 66.0% |
| io.oncalllens.connector | 92.9% | 82.4% |
| io.oncalllens.connector.confluence | 86.5% | 58.3% |
| io.oncalllens.connector.datadog | 89.9% | 56.9% |
| io.oncalllens.connector.demo | 98.2% | 69.8% |
| io.oncalllens.connector.grafana | 92.5% | 60.3% |
| io.oncalllens.connector.jira | 95.7% | 67.2% |
| io.oncalllens.connector.mcp | 84.8% | 65.1% |
| io.oncalllens.connector.opsgenie | 83.2% | 66.7% |
| io.oncalllens.connector.pagerduty | 88.4% | 69.6% |
| io.oncalllens.connector.plugin | 79.1% | 60.6% |
| io.oncalllens.connector.sentry | 94.4% | 57.1% |
| io.oncalllens.connector.servicenow | 89.9% | 62.9% |
| io.oncalllens.connector.slack | 93.0% | 75.9% |
| io.oncalllens.connector.yaml | 93.3% | 71.8% |
| io.oncalllens.connector.zendesk | 100.0% | 66.7% |
| io.oncalllens.console | 88.3% | 64.7% |
| io.oncalllens.http | 80.6% | 65.4% |
| io.oncalllens.investigate | 86.7% | 63.0% |
| io.oncalllens.json | 100.0% | 91.3% |
| io.oncalllens.kb | 82.9% | 64.6% |
| io.oncalllens.llm | 85.4% | 55.3% |
| io.oncalllens.mcp | 92.0% | 63.5% |
| io.oncalllens.memory | 90.6% | 75.0% |
| io.oncalllens.metrics | 86.6% | 60.9% |
| io.oncalllens.model | 89.4% | 100.0% |
| io.oncalllens.postmortem | 90.8% | 68.2% |
| io.oncalllens.report | 93.3% | 72.4% |
| io.oncalllens.security | 84.6% | 67.8% |
| io.oncalllens.tools | 85.6% | 68.7% |
| io.oncalllens.topology | 91.0% | 70.8% |
| io.oncalllens.webhook | 86.7% | 70.3% |
