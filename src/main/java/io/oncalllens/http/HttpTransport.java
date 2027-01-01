package io.oncalllens.http;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

public interface HttpTransport {
    HttpResponse send(String method, String url, Map<String, String> headers, String body);

    record HttpResponse(int status, String body, Map<String, String> headers) {
        public HttpResponse(int status, String body) {
            this(status, body, Map.of());
        }

        public HttpResponse {
            headers = headers == null ? Map.of() : Map.copyOf(headers);
        }

        public boolean ok() {
            return status >= 200 && status < 300;
        }

        public String header(String name) {
            if (name == null || headers.isEmpty()) {
                return null;
            }
            String direct = headers.get(name);
            if (direct != null) {
                return direct;
            }
            String wanted = name.toLowerCase(Locale.ROOT);
            for (Map.Entry<String, String> entry : headers.entrySet()) {
                if (entry.getKey() != null && entry.getKey().toLowerCase(Locale.ROOT).equals(wanted)) {
                    return entry.getValue();
                }
            }
            return null;
        }

        public static Map<String, String> copyHeaders(Map<String, String> source) {
            if (source == null || source.isEmpty()) {
                return Map.of();
            }
            Map<String, String> copy = new LinkedHashMap<>();
            source.forEach((key, value) -> {
                if (key != null && value != null) {
                    copy.put(key, value);
                }
            });
            return copy;
        }
    }
}
