package io.oncalllens.webhook;

import io.oncalllens.json.Jsons;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

public final class WebhookServlet extends HttpServlet {
    private final WebhookRuntime runtime;

    public WebhookServlet(WebhookRuntime runtime) {
        this.runtime = runtime;
    }

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        String path = req.getPathInfo() == null ? "" : req.getPathInfo();
        if (path.startsWith("/investigations/")) {
            String id = path.substring("/investigations/".length());
            write(resp, 200, runtime.investigation(id));
            return;
        }
        write(resp, 200, Jsons.stringify(Map.of("ok", true, "deliveries", runtime.deliveryCount())));
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        String path = req.getPathInfo() == null ? "" : req.getPathInfo();
        String source = path.startsWith("/") ? path.substring(1) : path;
        if (source.contains("/")) {
            source = source.substring(0, source.indexOf('/'));
        }
        String body = new String(req.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        Map<String, String> headers = new LinkedHashMap<>();
        var names = req.getHeaderNames();
        while (names.hasMoreElements()) {
            String name = names.nextElement();
            headers.put(name, req.getHeader(name));
        }
        Map<String, Object> result = runtime.accept(source, body, headers);
        int status = result.get("status") instanceof Number n ? n.intValue() : 202;
        if (Boolean.FALSE.equals(result.get("accepted")) && status == 202) {
            status = 400;
        }
        write(resp, status, Jsons.stringify(result));
    }

    private static void write(HttpServletResponse resp, int status, String body) throws IOException {
        resp.setStatus(status);
        resp.setContentType("application/json");
        resp.getOutputStream().write(body.getBytes(StandardCharsets.UTF_8));
    }
}
