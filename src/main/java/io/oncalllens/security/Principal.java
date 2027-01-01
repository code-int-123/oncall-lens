package io.oncalllens.security;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public record Principal(String subject, String username, List<String> groups, Set<String> teams, boolean admin, boolean local) {
    public static Principal localUser() {
        return new Principal("local", "local", List.of(), Set.of("*"), true, true);
    }

    public static Principal anonymousHttp() {
        return new Principal("anonymous", "anonymous", List.of(), Set.of(), false, false);
    }

    public boolean canAccess(List<String> allowedTeams) {
        if (admin || local || teams.contains("*")) {
            return true;
        }
        if (allowedTeams == null || allowedTeams.isEmpty()) {
            return true;
        }
        for (String team : allowedTeams) {
            if (team != null && teams.contains(team)) {
                return true;
            }
        }
        return false;
    }

    public Set<String> teamSet() {
        return teams == null ? Set.of() : new LinkedHashSet<>(teams);
    }
}
