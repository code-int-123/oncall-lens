package io.oncalllens.webhook;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;

public final class WebhookVerifier {
    private WebhookVerifier() {}

    public static String hmacHex(String secret, String body) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal((body == null ? "" : body).getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("Unable to sign webhook body", e);
        }
    }

    public static String signFixture(String secret, String bodyWithoutSignature) {
        return "sha256=" + hmacHex(secret, bodyWithoutSignature);
    }

    public static boolean verify(String secret, String body, Map<String, String> headers, boolean allowUnsigned) {
        if (secret == null || secret.isBlank()) {
            return allowUnsigned;
        }
        String presented = headerSignature(headers);
        if (presented.isBlank()) {
            presented = bodySignature(body);
        }
        if (presented.isBlank()) {
            return false;
        }
        String expectedBody = stripSignatureField(body);
        String hex = hmacHex(secret, presented.startsWith("body:") ? body : expectedBody);
        String rawHex = hmacHex(secret, body == null ? "" : body);
        // During secret rotation the vendor sends one signature per active secret; any match is enough.
        for (String candidate : presented.split(",")) {
            String normalized = normalize(candidate);
            if (constantEquals(normalized, hex) || constantEquals(normalized, rawHex)) {
                return true;
            }
        }
        return false;
    }

    static String headerSignature(Map<String, String> headers) {
        if (headers == null) {
            return "";
        }
        for (Map.Entry<String, String> entry : headers.entrySet()) {
            if (entry.getKey() == null || entry.getValue() == null) {
                continue;
            }
            String key = entry.getKey().toLowerCase(Locale.ROOT);
            if (key.equals("x-pagerduty-signature") || key.equals("x-opsgenie-signature")
                    || key.equals("x-alertmanager-signature") || key.equals("x-grafana-alerting-signature")
                    || key.equals("x-datadog-signature") || key.equals("x-hub-signature-256")
                    || key.equals("x-signature")) {
                return entry.getValue();
            }
        }
        return "";
    }

    static String bodySignature(String body) {
        if (body == null) {
            return "";
        }
        int at = body.indexOf("\"signature\"");
        if (at < 0) {
            return "";
        }
        int colon = body.indexOf(':', at);
        int start = body.indexOf('"', colon + 1);
        int end = start < 0 ? -1 : body.indexOf('"', start + 1);
        return start < 0 || end < 0 ? "" : body.substring(start + 1, end);
    }

    static String stripSignatureField(String body) {
        if (body == null) {
            return "";
        }
        return body.replaceAll(",?\\s*\"signature\"\\s*:\\s*\"[^\"]*\"", "").replaceAll("\\{\\s*,", "{");
    }

    static String normalize(String signature) {
        String value = signature == null ? "" : signature.trim();
        if (value.regionMatches(true, 0, "sha256=", 0, 7)) {
            value = value.substring(7);
        }
        if (value.regionMatches(true, 0, "v1=", 0, 3)) {
            value = value.substring(3);
        }
        return value.trim().toLowerCase(Locale.ROOT);
    }

    static boolean constantEquals(String left, String right) {
        byte[] a = (left == null ? "" : left).getBytes(StandardCharsets.UTF_8);
        byte[] b = (right == null ? "" : right).getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(a, b);
    }
}
