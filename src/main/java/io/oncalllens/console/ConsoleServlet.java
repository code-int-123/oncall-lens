package io.oncalllens.console;

import io.oncalllens.json.Jsons;
import io.oncalllens.security.Principal;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

public final class ConsoleServlet extends HttpServlet {
    private final ConsoleService console;

    public ConsoleServlet(ConsoleService console) {
        this.console = console;
    }

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        Principal principal = principal(req);
        String path = req.getPathInfo() == null ? "/" : req.getPathInfo();
        try {
            if ("/".equals(path) || path.isBlank()) {
                html(resp, page("Investigations", listHtml(console.list(principal))));
                return;
            }
            if (path.startsWith("/investigations/")) {
                String id = path.substring("/investigations/".length());
                if (id.endsWith("/postmortem")) {
                    String incidentId = id.substring(0, id.length() - "/postmortem".length());
                    String service = req.getParameter("service");
                    Map<String, Object> postmortem = console.postmortem(incidentId, service, principal);
                    html(resp, page("Postmortem " + incidentId,
                            "<pre>" + esc(String.valueOf(postmortem.get("body"))) + "</pre>"
                                    + detailHtml(incidentId, Map.of("investigation", "", "review", postmortem.get("review")))));
                    return;
                }
                String service = req.getParameter("service");
                if (service == null || service.isBlank()) {
                    service = console.serviceFor(id);
                }
                console.seedDraft(id, service, principal);
                Map<String, Object> detail = console.detail(id, principal);
                html(resp, page("Investigation " + id, detailHtml(id, detail)));
                return;
            }
            if (path.startsWith("/api/investigations")) {
                json(resp, 200, console.list(principal));
                return;
            }
            json(resp, 404, Map.of("error", "not found"));
        } catch (SecurityException e) {
            json(resp, 403, Map.of("error", e.getMessage()));
        } catch (RuntimeException e) {
            json(resp, 400, Map.of("error", e.getMessage()));
        }
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        Principal principal = principal(req);
        String path = req.getPathInfo() == null ? "" : req.getPathInfo();
        String body = new String(req.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        boolean formPost = isForm(req, body);
        try {
            if (path.startsWith("/investigations/") && path.endsWith("/edit")) {
                String id = path.substring("/investigations/".length(), path.length() - "/edit".length());
                Map<String, Object> form = form(body);
                Map<String, Object> edited = console.edit(id, String.valueOf(form.getOrDefault("service", "")),
                        String.valueOf(form.getOrDefault("body", body)), principal);
                finish(resp, formPost, id, edited);
                return;
            }
            if (path.startsWith("/investigations/") && path.endsWith("/approve")) {
                String id = path.substring("/investigations/".length(), path.length() - "/approve".length());
                finish(resp, formPost, id, console.approve(id, principal));
                return;
            }
            if (path.startsWith("/investigations/") && path.endsWith("/save")) {
                String id = path.substring("/investigations/".length(), path.length() - "/save".length());
                finish(resp, formPost, id, console.requestSave(id, principal));
                return;
            }
            json(resp, 404, Map.of("error", "not found"));
        } catch (SecurityException e) {
            json(resp, 403, Map.of("error", e.getMessage()));
        } catch (RuntimeException e) {
            json(resp, 400, Map.of("error", e.getMessage()));
        }
    }

    private static boolean isForm(HttpServletRequest req, String body) {
        String type = req.getContentType();
        return type != null && type.startsWith("application/x-www-form-urlencoded")
                || (body != null && body.contains("=") && !body.trim().startsWith("{"));
    }

    private static void finish(HttpServletResponse resp, boolean formPost, String incidentId, Object body)
            throws IOException {
        if (formPost) {
            resp.setStatus(303);
            resp.setHeader("Location", "/console/investigations/" + incidentId);
            return;
        }
        json(resp, 200, body);
    }

    private static Principal principal(HttpServletRequest req) {
        Object attr = req.getAttribute("oncall.principal");
        return attr instanceof Principal p ? p : Principal.anonymousHttp();
    }

    private static String listHtml(List<Map<String, Object>> rows) {
        StringBuilder sb = new StringBuilder("<ul>");
        for (Map<String, Object> row : rows) {
            sb.append("<li><a href=\"/console/investigations/").append(esc(String.valueOf(row.get("incidentId"))))
                    .append("?service=").append(esc(String.valueOf(row.get("service")))).append("\">")
                    .append(esc(String.valueOf(row.get("incidentId")))).append("</a> ")
                    .append(esc(String.valueOf(row.get("service")))).append(" ")
                    .append(esc(String.valueOf(row.get("status")))).append("</li>");
        }
        sb.append("</ul>");
        return sb.toString();
    }

    private static String detailHtml(String id, Map<String, Object> detail) {
        Object review = detail.get("review");
        String body = review instanceof Map<?, ?> map ? String.valueOf(map.get("body")) : "";
        String status = review instanceof Map<?, ?> map ? String.valueOf(map.get("status")) : "draft";
        return "<p>Status: " + esc(status) + "</p>"
                + "<h2>Investigation</h2><pre>" + esc(String.valueOf(detail.get("investigation"))) + "</pre>"
                + "<h2>Report draft</h2>"
                + "<form method=\"post\" action=\"/console/investigations/" + esc(id) + "/edit\">"
                + "<textarea name=\"body\" rows=\"16\" cols=\"100\">" + esc(body) + "</textarea>"
                + "<p><button type=\"submit\">Save draft</button></p></form>"
                + "<form method=\"post\" action=\"/console/investigations/" + esc(id) + "/approve\"><button>Approve</button></form>"
                + "<form method=\"post\" action=\"/console/investigations/" + esc(id) + "/save\"><button>Save to knowledge base</button></form>"
                + "<p><a href=\"/console/investigations/" + esc(id) + "/postmortem\">Open postmortem</a></p>"
                + "<p><a href=\"/console\">Back to incidents</a></p>";
    }

    private static Map<String, Object> form(String body) {
        if (body != null && body.trim().startsWith("{")) {
            return Jsons.MAPPER.convertValue(Jsons.parse(body), Map.class);
        }
        Map<String, Object> out = new java.util.LinkedHashMap<>();
        if (body == null) {
            return out;
        }
        for (String part : body.split("&")) {
            int eq = part.indexOf('=');
            if (eq > 0) {
                out.put(decode(part.substring(0, eq)), decode(part.substring(eq + 1)));
            }
        }
        if (!out.containsKey("body") && !body.contains("=")) {
            out.put("body", body);
        }
        return out;
    }

    private static String decode(String value) {
        return java.net.URLDecoder.decode(value.replace("+", "%20"), StandardCharsets.UTF_8);
    }

    private static String page(String title, String body) {
        return "<!doctype html><html><head><meta charset=\"utf-8\"><title>" + esc(title)
                + "</title></head><body><h1>" + esc(title) + "</h1>" + body + "</body></html>";
    }

    private static String esc(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    private static void html(HttpServletResponse resp, String body) throws IOException {
        resp.setStatus(200);
        resp.setContentType("text/html; charset=utf-8");
        resp.getOutputStream().write(body.getBytes(StandardCharsets.UTF_8));
    }

    private static void json(HttpServletResponse resp, int status, Object body) throws IOException {
        resp.setStatus(status);
        resp.setContentType("application/json");
        resp.getOutputStream().write(Jsons.pretty(body).getBytes(StandardCharsets.UTF_8));
    }
}
