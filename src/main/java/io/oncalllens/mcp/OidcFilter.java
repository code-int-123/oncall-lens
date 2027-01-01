package io.oncalllens.mcp;

import io.oncalllens.security.Principal;
import io.oncalllens.security.SecurityRuntime;
import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

public final class OidcFilter implements Filter {
    private final SecurityRuntime security;

    public OidcFilter(SecurityRuntime security) {
        this.security = security;
    }

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        HttpServletRequest req = (HttpServletRequest) request;
        HttpServletResponse resp = (HttpServletResponse) response;
        try {
            Principal principal = security.authenticate(req.getHeader("Authorization"));
            req.setAttribute("oncall.principal", principal);
            chain.doFilter(request, response);
        } catch (SecurityException e) {
            unauthorized(resp, e.getMessage());
        } catch (RuntimeException e) {
            unauthorized(resp, "Authentication failed");
        }
    }

    private static void unauthorized(HttpServletResponse resp, String message) throws IOException {
        resp.setStatus(401);
        resp.setContentType("application/json");
        String safe = message == null ? "Authentication failed" : message.replace("\"", "'");
        resp.getOutputStream().write(("{\"error\":\"" + safe + "\"}").getBytes(StandardCharsets.UTF_8));
    }
}
