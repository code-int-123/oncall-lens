package io.oncalllens.e2e;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class GoldenReportNormalizer {
    private static final Pattern TIMESTAMP = Pattern.compile("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(?:\\.\\d+)?Z");
    private static final Pattern LOCAL_TIME = Pattern.compile("\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}");
    private static final Pattern LOCAL_PORT = Pattern.compile("localhost:\\d+");
    private static final Pattern ABSOLUTE_KB = Pattern.compile("(?:/[^\"\\s\\\\]+)+/(e2e/kb/[^\"\\s\\\\]+)");
    private static final Pattern SCORE = Pattern.compile("(\\\\?\"score\\\\?\"\\s*:\\s*\\\\?\")([0-9]+(?:\\.[0-9]+)?)(\\\\?\")");
    private static final Pattern SOURCES = Pattern.compile("(\\\\?\"sources\\\\?\"\\s*:\\s*\\[)(.*?)(\\])", Pattern.DOTALL);
    private static final Pattern QUOTED = Pattern.compile("\\\\?\"([^\"\\\\]+)\\\\?\"");

    private GoldenReportNormalizer() {}

    static String normalise(String text, Path repoRoot) {
        String out = TIMESTAMP.matcher(text).replaceAll("<ts>");
        out = LOCAL_TIME.matcher(out).replaceAll("<ts>");
        out = LOCAL_PORT.matcher(out).replaceAll("localhost:<port>");
        if (repoRoot != null) {
            String root = repoRoot.toAbsolutePath().normalize().toString();
            out = out.replace(root + "/", "");
            out = out.replace(root, ".");
        }
        out = ABSOLUTE_KB.matcher(out).replaceAll("$1");
        out = SCORE.matcher(out).replaceAll("$1<score>$3");
        return sortSources(out);
    }

    private static String sortSources(String text) {
        Matcher matcher = SOURCES.matcher(text);
        StringBuilder out = new StringBuilder();
        while (matcher.find()) {
            List<String> items = new ArrayList<>();
            Matcher quoted = QUOTED.matcher(matcher.group(2));
            while (quoted.find()) {
                items.add(quoted.group());
            }
            items.sort(String::compareTo);
            String joined = String.join(", ", items);
            matcher.appendReplacement(out, Matcher.quoteReplacement(matcher.group(1) + " " + joined + " " + matcher.group(3)));
        }
        matcher.appendTail(out);
        return out.toString();
    }
}
