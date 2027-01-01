package io.oncalllens.connector.api.model;

import java.util.List;

public record KbDocument(String id, String source, String title, String path, String text, List<String> allowedTeams) {
    public KbDocument(String id, String source, String title, String path, String text) {
        this(id, source, title, path, text, List.of());
    }
}
