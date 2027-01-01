package io.oncalllens.mcp;

import io.oncalllens.json.Jsons;
import io.oncalllens.security.AuthContext;
import io.oncalllens.security.Principal;
import io.oncalllens.security.SecurityRuntime;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;

public final class ApprovalServlet extends HttpServlet {
    private final SecurityRuntime security;

    public ApprovalServlet(SecurityRuntime security) {
        this.security = security;
    }

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        handle(req, resp, false);
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        handle(req, resp, true);
    }

    private void handle(HttpServletRequest req, HttpServletResponse resp, boolean approve) throws IOException {
        try {
            Principal principal = security.authenticate(req.getHeader("Authorization"));
            AuthContext.set(principal);
            String path = req.getPathInfo() == null ? "" : req.getPathInfo();
            Object body;
            if (approve) {
                String id = path.startsWith("/") ? path.substring(1) : path;
                if (id.isBlank()) {
                    throw new IllegalArgumentException("pending action id is required");
                }
                body = security.approvals.approve(id, principal);
            } else {
                body = Map.of("pending", security.approvals.listPending());
            }
            write(resp, 200, security.pii.redact(Jsons.pretty(body)));
        } catch (SecurityException e) {
            write(resp, 401, Jsons.stringify(Map.of("error", e.getMessage())));
        } catch (RuntimeException e) {
            write(resp, 400, Jsons.stringify(Map.of("error", e.getMessage() == null ? e.toString() : e.getMessage())));
        } finally {
            AuthContext.clear();
        }
    }

    private static void write(HttpServletResponse resp, int status, String body) throws IOException {
        resp.setStatus(status);
        resp.setContentType("application/json");
        resp.getOutputStream().write(body.getBytes(StandardCharsets.UTF_8));
    }
}
