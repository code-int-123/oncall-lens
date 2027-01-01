package io.oncalllens.security;

import io.oncalllens.config.AppConfig;
import io.oncalllens.http.JsonHttp;
import io.oncalllens.tools.OpsFacade;

public final class SecurityRuntime implements AutoCloseable {
    public final AppConfig config;
    public final boolean httpMode;
    public final SecretRedactor secrets;
    public final PiiRedactor pii;
    public final AuditLog audit;
    public final ApprovalService approvals;
    public final OidcVerifier oidc;
    public final TokenVault tokens;
    public final OAuthRefreshService oauth;

    public SecurityRuntime(AppConfig config, JsonHttp http, SecretRedactor secrets, boolean httpMode) {
        this.config = config;
        this.httpMode = httpMode;
        this.secrets = secrets;
        this.pii = new PiiRedactor(config, secrets, httpMode);
        this.audit = new AuditLog(config, pii);
        this.approvals = new ApprovalService(config, audit);
        this.oidc = new OidcVerifier(config.security.oidc, http);
        this.tokens = new TokenVault(config);
        this.oauth = new OAuthRefreshService(config, http, tokens);
    }

    public void bind(OpsFacade facade) {
        approvals.setFacade(facade);
    }

    public Principal authenticate(String authorizationHeader) {
        if (oidc.enabled()) {
            return oidc.verify(authorizationHeader);
        }
        return httpMode ? Principal.anonymousHttp() : Principal.localUser();
    }

    @Override
    public void close() {
        audit.close();
        approvals.close();
        tokens.close();
    }
}
