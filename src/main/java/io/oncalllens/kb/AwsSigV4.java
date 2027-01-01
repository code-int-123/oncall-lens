package io.oncalllens.kb;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * AWS Signature Version 4 using only the JDK. Used for Bedrock Runtime.
 */
public final class AwsSigV4 {
    private static final DateTimeFormatter AMZ_DATE = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'")
            .withZone(ZoneOffset.UTC);
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyyMMdd").withZone(ZoneOffset.UTC);

    private AwsSigV4() {}

    public static Map<String, String> sign(String method, URI uri, Map<String, String> headers, String body,
                                           String accessKey, String secretKey, String sessionToken,
                                           String region, String service, Instant now) {
        Instant at = now == null ? Instant.now() : now;
        String amzDate = AMZ_DATE.format(at);
        String dateStamp = DATE.format(at);
        String payload = body == null ? "" : body;
        String payloadHash = hex(sha256(payload));

        Map<String, String> signed = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        if (headers != null) {
            headers.forEach((k, v) -> signed.put(k.toLowerCase(Locale.ROOT), v.trim()));
        }
        signed.put("host", uri.getHost());
        signed.put("x-amz-date", amzDate);
        signed.put("x-amz-content-sha256", payloadHash);
        if (sessionToken != null && !sessionToken.isBlank()) {
            signed.put("x-amz-security-token", sessionToken);
        }

        StringBuilder canonicalHeaders = new StringBuilder();
        StringBuilder signedHeaders = new StringBuilder();
        boolean first = true;
        for (Map.Entry<String, String> entry : signed.entrySet()) {
            canonicalHeaders.append(entry.getKey()).append(':').append(entry.getValue()).append('\n');
            if (!first) {
                signedHeaders.append(';');
            }
            signedHeaders.append(entry.getKey());
            first = false;
        }

        String canonicalUri = uri.getRawPath() == null || uri.getRawPath().isBlank() ? "/" : uri.getRawPath();
        String canonicalQuery = uri.getRawQuery() == null ? "" : uri.getRawQuery();
        String canonicalRequest = method.toUpperCase(Locale.ROOT) + '\n'
                + canonicalUri + '\n'
                + canonicalQuery + '\n'
                + canonicalHeaders + '\n'
                + signedHeaders + '\n'
                + payloadHash;
        String credentialScope = dateStamp + '/' + region + '/' + service + "/aws4_request";
        String stringToSign = "AWS4-HMAC-SHA256\n" + amzDate + '\n' + credentialScope + '\n' + hex(sha256(canonicalRequest));
        byte[] signingKey = hmac(hmac(hmac(hmac(("AWS4" + secretKey).getBytes(StandardCharsets.UTF_8), dateStamp),
                region), service), "aws4_request");
        String signature = hex(hmac(signingKey, stringToSign));

        Map<String, String> out = new LinkedHashMap<>();
        signed.forEach((key, value) -> {
            // Java's HttpClient forbids setting Host; the signature still covers it.
            if (!"host".equalsIgnoreCase(key)) {
                out.put(key, value);
            }
        });
        out.put("Authorization", "AWS4-HMAC-SHA256 Credential=" + accessKey + '/' + credentialScope
                + ", SignedHeaders=" + signedHeaders + ", Signature=" + signature);
        return out;
    }

    static byte[] sha256(String value) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    static byte[] hmac(byte[] key, String value) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return mac.doFinal(value.getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            throw new IllegalStateException("HMAC-SHA256 unavailable", e);
        }
    }

    static String hex(byte[] bytes) {
        StringBuilder out = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            out.append(String.format("%02x", b));
        }
        return out.toString();
    }
}
