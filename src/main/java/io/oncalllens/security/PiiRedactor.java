package io.oncalllens.security;

import io.oncalllens.config.AppConfig;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

public final class PiiRedactor {
    private static final Pattern EMAIL = Pattern.compile("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}");
    private static final Pattern PHONE = Pattern.compile("(?<!\\d)(?:\\+?\\d{1,3}[\\s.-]?)?(?:\\(?\\d{3}\\)?[\\s.-]?)\\d{3}[\\s.-]?\\d{4}(?!\\d)");
    private static final Pattern IPV4 = Pattern.compile("\\b(?:(?:25[0-5]|2[0-4]\\d|[01]?\\d\\d?)\\.){3}(?:25[0-5]|2[0-4]\\d|[01]?\\d\\d?)\\b");
    private static final Pattern CARD = Pattern.compile("\\b(?:\\d[ -]*?){13,19}\\b");
    private static final Pattern JWT = Pattern.compile("eyJ[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+");
    private static final Pattern OBFUSCATED_EMAIL = Pattern.compile(
            "(?i)\\b[A-Z0-9._%+-]+\\s*(?:\\[at\\]|\\(at\\)|\\sat\\s)\\s*[A-Z0-9.-]+\\s*(?:\\[dot\\]|\\(dot\\)|\\sdot\\s)\\s*[A-Z]{2,}\\b");
    private static final Pattern SSN = Pattern.compile("\\b\\d{3}-\\d{2}-\\d{4}\\b");
    private static final Pattern UUID = Pattern.compile(
            "\\b[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}\\b");

    private final boolean enabled;
    private final boolean redactIps;
    private final SecretRedactor secrets;
    private final List<Pattern> extra = new ArrayList<>();

    public PiiRedactor(AppConfig config, SecretRedactor secrets, boolean httpMode) {
        boolean defaultOn = httpMode;
        this.enabled = config.security.pii.enabled == null ? defaultOn : config.security.pii.enabled;
        this.redactIps = config.security.pii.redactIps;
        this.secrets = secrets == null ? new SecretRedactor() : secrets;
        if (config.security.pii.extraPatterns != null) {
            for (String pattern : config.security.pii.extraPatterns) {
                if (pattern != null && !pattern.isBlank()) {
                    extra.add(Pattern.compile(pattern));
                }
            }
        }
    }

    public boolean enabled() {
        return enabled;
    }

    public String redact(String input) {
        if (input == null || input.isEmpty()) {
            return input;
        }
        String out = secrets.redact(input);
        if (!enabled) {
            return out;
        }
        out = EMAIL.matcher(out).replaceAll("[redacted-email]");
        out = OBFUSCATED_EMAIL.matcher(out).replaceAll("[redacted-email]");
        java.util.List<String> ids = new java.util.ArrayList<>();
        out = UUID.matcher(out).replaceAll(match -> {
            ids.add(match.group());
            return "\u0000uuid" + (ids.size() - 1) + "\u0000";
        });
        out = SSN.matcher(out).replaceAll("[redacted-ssn]");
        out = PHONE.matcher(out).replaceAll("[redacted-phone]");
        out = CARD.matcher(out).replaceAll("[redacted-card]");
        for (int i = 0; i < ids.size(); i++) {
            out = out.replace("\u0000uuid" + i + "\u0000", ids.get(i));
        }
        out = JWT.matcher(out).replaceAll("[redacted-token]");
        if (redactIps) {
            out = IPV4.matcher(out).replaceAll("[redacted-ip]");
        }
        for (Pattern pattern : extra) {
            out = pattern.matcher(out).replaceAll("[redacted]");
        }
        return out;
    }
}
