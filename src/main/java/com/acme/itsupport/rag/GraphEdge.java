package com.acme.itsupport.rag;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * A directed, labelled relationship: from --relation--> to.
 * {@code source} says where the edge came from (null = curated graph.json).
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record GraphEdge(String from, String relation, String to, String source) {

    @JsonCreator
    public GraphEdge {
    }

    public GraphEdge(String from, String relation, String to) {
        this(from, relation, to, null);
    }

    /** Two edges are the same relationship regardless of where they came from. */
    public boolean sameAs(GraphEdge other) {
        return from.equals(other.from) && relation.equals(other.relation) && to.equals(other.to);
    }

    public boolean touches(String nodeId) {
        return from.equals(nodeId) || to.equals(nodeId);
    }
}
