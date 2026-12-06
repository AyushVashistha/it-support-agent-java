package com.acme.itsupport.rag;

import java.util.ArrayList;
import java.util.List;

/** A walk through the graph from {@code start}. Each hop remembers if the edge was followed forwards. */
public record GraphPath(String start, List<Hop> hops) {

    public record Hop(GraphEdge edge, boolean forward) {

        String target() {
            return forward ? edge.to() : edge.from();
        }
    }

    public static GraphPath startingAt(String nodeId) {
        return new GraphPath(nodeId, List.of());
    }

    public GraphPath then(GraphEdge edge, boolean forward) {
        List<Hop> next = new ArrayList<>(hops);
        next.add(new Hop(edge, forward));
        return new GraphPath(start, List.copyOf(next));
    }

    public int length() {
        return hops.size();
    }

    public String end() {
        return hops.isEmpty() ? start : hops.get(hops.size() - 1).target();
    }
}
