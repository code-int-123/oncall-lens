package io.oncalllens.http;

import java.util.Map;

public interface HttpTransport {
    HttpResponse send(String method, String url, Map<String, String> headers, String body);

    record HttpResponse(int status, String body) {
        public boolean ok() {
            return status >= 200 && status < 300;
        }
    }
}
