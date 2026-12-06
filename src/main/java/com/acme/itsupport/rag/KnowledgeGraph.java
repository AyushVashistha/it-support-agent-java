package com.acme.itsupport.rag;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** In-memory knowledge graph (adjacency lists). Edges can be walked in both directions. */
public class KnowledgeGraph {

    private final Map<String, GraphNode> nodes = new LinkedHashMap<>();
    private final Map<String, List<GraphEdge>> edgesByNode = new HashMap<>();

    public KnowledgeGraph(GraphData data) {
        data.nodes().forEach(n -> nodes.put(n.id(), n));
        for (GraphEdge edge : data.edges()) {
            if (nodes.containsKey(edge.from()) && nodes.containsKey(edge.to())) {
                edgesByNode.computeIfAbsent(edge.from(), k -> new ArrayList<>()).add(edge);
                edgesByNode.computeIfAbsent(edge.to(), k -> new ArrayList<>()).add(edge);
            }
        }
    }

    public Collection<GraphNode> nodes() {
        return nodes.values();
    }

    public Optional<GraphNode> node(String id) {
        return Optional.ofNullable(nodes.get(id));
    }

    public int edgeCount() {
        return (int) edgesByNode.values().stream().mapToLong(List::size).sum() / 2;
    }

    /** Breadth-first search: the shortest path to every node within {@code maxHops} of {@code startId}. */
    public Map<String, GraphPath> shortestPaths(String startId, int maxHops) {
        Map<String, GraphPath> found = new LinkedHashMap<>();
        Deque<GraphPath> queue = new ArrayDeque<>();
        queue.add(GraphPath.startingAt(startId));
        found.put(startId, GraphPath.startingAt(startId));
        while (!queue.isEmpty()) {
            GraphPath path = queue.poll();
            if (path.length() == maxHops) {
                continue;
            }
            for (GraphEdge edge : edgesByNode.getOrDefault(path.end(), List.of())) {
                boolean forward = edge.from().equals(path.end());
                GraphPath next = path.then(edge, forward);
                if (!found.containsKey(next.end())) {
                    found.put(next.end(), next);
                    if (!nodes.get(next.end()).isArticle()) {
                        queue.add(next);
                    }
                }
            }
        }
        return found;
    }

    /** Human-readable path, e.g. "Account locked <-can_cause- Password changed -documented_in-> After changing...". */
    public String describe(GraphPath path) {
        StringBuilder text = new StringBuilder(label(path.start()));
        for (GraphPath.Hop hop : path.hops()) {
            String relation = hop.edge().relation();
            text.append(hop.forward() ? " -" + relation + "-> " : " <-" + relation + "- ");
            text.append(label(hop.target()));
        }
        return text.toString();
    }

    private String label(String id) {
        return node(id).map(GraphNode::label).orElse(id);
    }
}
