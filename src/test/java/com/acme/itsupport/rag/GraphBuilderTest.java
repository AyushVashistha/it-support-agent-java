package com.acme.itsupport.rag;

import com.acme.itsupport.domain.KbArticle;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GraphBuilderTest {

    @Test
    void buildsNodesEdgesAndArticleLinksFromExtractedTriples() {
        TripleExtractor fake = article -> List.of(
                new Triple("Password changed", "Event", "can_cause", "Account locked", "Symptom"),
                new Triple("VPN", "Component", "authenticates_with", "Password", "Component"));
        GraphData data = new GraphBuilder(fake).build(List.of(new KbArticle("a.md", "Article A", "text")));

        assertEquals(5, data.nodes().size());
        assertTrue(data.edges().contains(new GraphEdge("password_changed", "can_cause", "account_locked")));
        assertTrue(data.edges().contains(new GraphEdge("vpn", "documented_in", "kb:a.md")));
        GraphNode vpn = data.nodes().stream().filter(n -> n.id().equals("vpn")).findFirst().orElseThrow();
        assertEquals("vpn", vpn.category());
        assertEquals(List.of("vpn"), vpn.aliases());

        RetrievalResult result = new GraphRetriever(new KnowledgeGraph(data),
                List.of(new KbArticle("a.md", "Article A", "text")), null, 2).retrieve("account locked again");
        assertEquals("a.md", result.articles().get(0).id());
    }
}
