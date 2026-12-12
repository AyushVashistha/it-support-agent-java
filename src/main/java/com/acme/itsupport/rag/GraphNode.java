package com.acme.itsupport.rag;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * A knowledge-graph node. Types: Component, Symptom, Event, Article (plus Conversation for chat nodes).
 * {@code category} links a Component to a ticket category (may be null).
 * {@code source} says where the node came from (null = curated graph.json).
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record GraphNode(String id, String type, String label, String category, List<String> aliases,
                        String source) {

    @JsonCreator
    public GraphNode {
        aliases = aliases == null ? List.of() : List.copyOf(aliases);
    }

    public GraphNode(String id, String type, String label, String category, List<String> aliases) {
        this(id, type, label, category, aliases, null);
    }

    @JsonIgnore
    public boolean isArticle() {
        return "Article".equals(type);
    }

    public GraphNode withAlias(String alias) {
        String normalized = alias.trim().toLowerCase(Locale.ROOT);
        if (aliases.contains(normalized)) {
            return this;
        }
        List<String> more = new ArrayList<>(aliases);
        more.add(normalized);
        return new GraphNode(id, type, label, category, more, source);
    }
}
