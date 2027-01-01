package io.oncalllens.e2e;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

@Tag("scenario2")
class VendorOpenApiContractE2eTest {
    static Stream<Arguments> specs() {
        return Stream.of(
                Arguments.of("pagerduty",
                        "https://raw.githubusercontent.com/PagerDuty/api-schema/main/reference/REST/openapiv3.json",
                        List.of("/incidents", "/incidents/{id}")),
                Arguments.of("github",
                        "https://raw.githubusercontent.com/github/rest-api-description/main/descriptions/api.github.com/api.github.com.json",
                        List.of("/repos/{owner}/{repo}/deployments", "/repos/{owner}/{repo}/releases",
                                "/repos/{owner}/{repo}/pulls", "/repos/{owner}/{repo}/actions/runs")),
                Arguments.of("slack",
                        "https://raw.githubusercontent.com/slackapi/slack-api-specs/master/web-api/slack_web_openapi_v2.json",
                        List.of("/conversations.history", "/conversations.list")),
                Arguments.of("jira",
                        "https://developer.atlassian.com/cloud/jira/platform/swagger-v3.v3.json",
                        List.of("/rest/api/3/search/jql", "/rest/api/3/issue/{issueIdOrKey}/comment")),
                Arguments.of("opsgenie",
                        "https://raw.githubusercontent.com/opsgenie/opsgenie-python-sdk/master/opsgenie-oas.json",
                        List.of("/v2/alerts", "/v2/alerts/{identifier}")),
                Arguments.of("servicenow",
                        "https://raw.githubusercontent.com/jj1985/servicenow-skills/HEAD/openapi/servicenow.openapi.yaml",
                        List.of("/api/now/table/{tableName}"))
        );
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("specs")
    void publishedSpecContainsThePathsWeCall(String vendor, String url, List<String> paths) throws Exception {
        Path cache = E2ePaths.workDir().resolve("openapi");
        Files.createDirectories(cache);
        Path file = cache.resolve(vendor + ".json");
        if (!Files.exists(file) || Files.size(file) < 100) {
            HttpResponse<String> response = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(20)).build()
                    .send(HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(40)).GET().build(),
                            HttpResponse.BodyHandlers.ofString());
            assumeTrue(response.statusCode() == 200 && (response.body().contains("\"paths\"") || response.body().contains("paths:")),
                    vendor + " OpenAPI was not published at " + url + " status=" + response.statusCode());
            Files.writeString(file, response.body());
        }
        String spec = Files.readString(file);
        assumeTrue(spec.contains("\"paths\"") || spec.contains("paths:"), vendor + " document is not an OpenAPI spec");
        for (String path : paths) {
            assertTrue(spec.contains("\"" + path + "\"") || spec.contains(path),
                    vendor + " spec is missing " + path);
        }
    }
}
