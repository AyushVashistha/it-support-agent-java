package com.acme.itsupport.rag;

import java.util.List;

/**
 * A knowledge-graph node. Types: Component, Symptom, Event, Article.
 * {@code category} links a Component to a ticket category (may be null).
 */
public record GraphNode(String id, String type, String label, String category, List<String> aliases) {

    public GraphNode {
        aliases = aliases == null ? List.of() : List.copyOf(aliases);
    }

    public boolean isArticle() {
        return "Article".equals(type);
    }
}
