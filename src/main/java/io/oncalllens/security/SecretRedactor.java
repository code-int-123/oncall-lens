package io.oncalllens.security;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Redacts secrets from log lines and error messages. Values registered at
 * startup (API tokens) are stripped in addition to common token patterns.
 */
public final class SecretRedactor {
    private static final Pattern BEARER = Pattern.compile("(?i)(bearer\\s+)[A-Za-z0-9._\\-+=/]+");
    private static final Pattern TOKEN_TOKEN = Pattern.compile("(?i)(token\\s+token=)[^\\s,;]+");
    private static final Pattern GENIE = Pattern.compile("(?i)(geniekey\\s+)[^\\s,;]+");
    private static final Pattern KEY_VALUE = Pattern.compile(
            "(?i)((?:api[_-]?key|api[_-]?token|auth[_-]?token|access[_-]?token|password|secret|authorization)\\s*[=:]\\s*)([^\\s,;]+)");
    private static final Pattern SLACK = Pattern.compile("xox[baprs]-[A-Za-z0-9-]+");
    private static final Pattern AWS_LIKE = Pattern.compile("(?i)(sk-|ghp_|github_pat_)[A-Za-z0-9_\\-]{8,}");

    private final List<String> knownSecrets = new ArrayList<>();

    public synchronized void remember(String secret) {
        if (secret != null && secret.length() >= 6) {
            knownSecrets.add(secret);
        }
    }

    public synchronized String redact(String input) {
        if (input == null || input.isEmpty()) {
            return input;
        }
        String out = input;
        for (String secret : knownSecrets) {
            out = out.replace(secret, "***");
        }
        out = BEARER.matcher(out).replaceAll("$1***");
        out = TOKEN_TOKEN.matcher(out).replaceAll("$1***");
        out = GENIE.matcher(out).replaceAll("$1***");
        out = KEY_VALUE.matcher(out).replaceAll("$1***");
        out = SLACK.matcher(out).replaceAll("***");
        out = AWS_LIKE.matcher(out).replaceAll("***");
        return out;
    }

    public static boolean looksSensitive(String key) {
        if (key == null) {
            return false;
        }
        String k = key.toLowerCase(Locale.ROOT);
        return k.contains("token") || k.contains("secret") || k.contains("password")
                || k.contains("api_key") || k.contains("apikey") || k.contains("authorization");
    }
}
