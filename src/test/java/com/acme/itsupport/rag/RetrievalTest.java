package com.acme.itsupport.rag;

import com.acme.itsupport.App;
import com.acme.itsupport.data.MarkdownArticleLoader;
import com.acme.itsupport.data.SqliteTicketStore;
import com.acme.itsupport.data.TicketStore;
import com.acme.itsupport.domain.KbArticle;
import com.acme.itsupport.support.TestSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Retrieval over the real sample data in data/. */
class RetrievalTest {

    @TempDir
    Path tempDir;
    private TicketStore tickets;
    private List<KbArticle> articles;
    private GraphRetriever graphRetriever;

    @BeforeEach
    void setUp() {
        tickets = new SqliteTicketStore(tempDir.resolve("t.db"), Path.of("data/tickets_seed.json"));
        articles = MarkdownArticleLoader.load(Path.of("data/kb"));
        graphRetriever = new GraphRetriever(new KnowledgeGraph(GraphData.load(Path.of("data/graph.json"))),
                articles, tickets, 2);
    }

    @Test
    void graphFindsRootCauseArticleThatKeywordSearchMisses() {
        String query = "I keep getting locked out";
        RetrievalResult graph = graphRetriever.retrieve(query);

        assertTrue(graph.entities().contains("Account locked (Symptom)"));
        assertEquals("account_locked_mfa.md", graph.articles().get(0).id());
        ScoredArticle rootCause = find(graph, "password_change_sync.md");
        assertEquals("Account locked <-can_cause- Password changed / reset -documented_in-> "
                + "After changing your corporate password", rootCause.graphPath());

        RetrievalResult keyword = new KeywordRetriever(articles).retrieve(query);
        assertTrue(keyword.articles().stream().noneMatch(a -> a.id().equals("password_change_sync.md")),
                "keyword search alone should not find the root-cause article");
    }

    @Test
    void graphAddsKnownOpenIssuesOnRelatedComponents() {
        RetrievalResult result = graphRetriever.retrieve("VPN keeps disconnecting");
        assertEquals("vpn_troubleshooting.md", result.articles().get(0).id());
        assertTrue(result.knownIssues().stream().anyMatch(k -> k.ticketId().equals("TKT-1004")));
    }

    @Test
    void hybridFallsBackToKeywordsWhenNoEntityIsLinked() {
        Retriever hybrid = App.createRetriever(TestSupport.config(tempDir), tickets);
        RetrievalResult result = hybrid.retrieve("guests need a daily code from reception");
        assertTrue(result.entities().isEmpty());
        assertEquals("wifi_office.md", result.articles().get(0).id());
        assertEquals("keyword", result.articles().get(0).foundBy());
    }

    @Test
    void hybridMergesBothSourcesAndRespectsTopK() {
        Retriever hybrid = App.createRetriever(TestSupport.config(tempDir), tickets);
        RetrievalResult result = hybrid.retrieve("How do I reset my VPN password?");
        assertEquals(3, result.articles().size());
        assertEquals("vpn_password_reset.md", result.articles().get(0).id());
        assertEquals("graph+keyword", result.articles().get(0).foundBy());
        assertFalse(result.articles().get(0).graphPath().isEmpty());
    }

    private static ScoredArticle find(RetrievalResult result, String id) {
        return result.articles().stream().filter(a -> a.id().equals(id)).findFirst().orElseThrow();
    }
}
