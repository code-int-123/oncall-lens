package io.oncalllens.security;

public final class AuthContext {
    private static final ThreadLocal<Principal> CURRENT = new ThreadLocal<>();

    private AuthContext() {}

    public static void set(Principal principal) {
        CURRENT.set(principal);
    }

    public static Principal current() {
        Principal principal = CURRENT.get();
        return principal == null ? Principal.localUser() : principal;
    }

    public static Principal currentOrNull() {
        return CURRENT.get();
    }

    public static void clear() {
        CURRENT.remove();
    }
}
