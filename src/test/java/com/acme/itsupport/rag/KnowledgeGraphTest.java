package com.acme.itsupport.rag;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KnowledgeGraphTest {

    private final KnowledgeGraph graph = new KnowledgeGraph(new GraphData(
            List.of(node("a", "Component"), node("b", "Component"), node("c", "Symptom"), node("kb:x", "Article")),
            List.of(new GraphEdge("a", "uses", "b"), new GraphEdge("c", "affects", "b"),
                    new GraphEdge("b", "documented_in", "kb:x"))));

    @Test
    void walksEdgesInBothDirectionsWithinHopLimit() {
        Map<String, GraphPath> oneHop = graph.shortestPaths("a", 1);
        assertEquals(List.of("a", "b"), List.copyOf(oneHop.keySet()));

        Map<String, GraphPath> twoHops = graph.shortestPaths("a", 2);
        assertTrue(twoHops.containsKey("c"), "reverse edge c->b should be walkable");
        assertEquals(2, twoHops.get("kb:x").length());
    }

    @Test
    void describesPathWithDirection() {
        GraphPath path = graph.shortestPaths("c", 2).get("kb:x");
        assertEquals("C -affects-> B -documented_in-> X", graph.describe(path));
        assertEquals("A -uses-> B <-affects- C", graph.describe(graph.shortestPaths("a", 2).get("c")));
    }

    @Test
    void articlesAreNotExpandedFurther() {
        GraphData data = new GraphData(List.of(node("a", "Component"), node("kb:x", "Article"), node("z", "Component")),
                List.of(new GraphEdge("a", "documented_in", "kb:x"), new GraphEdge("z", "documented_in", "kb:x")));
        assertFalse(new KnowledgeGraph(data).shortestPaths("a", 3).containsKey("z"));
    }

    private static GraphNode node(String id, String type) {
        String label = id.replace("kb:", "").toUpperCase();
        return new GraphNode(id, type, label, null, List.of(id));
    }
}
