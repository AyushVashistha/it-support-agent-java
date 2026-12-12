package com.acme.itsupport.knowledge;

import com.acme.itsupport.App;
import com.acme.itsupport.config.AppConfig;
import com.acme.itsupport.data.KnowledgeBase;
import com.acme.itsupport.data.SqliteTicketStore;
import com.acme.itsupport.data.TicketStore;
import com.acme.itsupport.domain.Decision;
import com.acme.itsupport.domain.Intent;
import com.acme.itsupport.observe.Metrics;
import com.acme.itsupport.rag.GraphData;
import com.acme.itsupport.rag.GraphStore;
import com.acme.itsupport.rag.HybridRetriever;
import com.acme.itsupport.rag.GraphRetriever;
import com.acme.itsupport.rag.KeywordRetriever;
import com.acme.itsupport.rag.LiveRetriever;
import com.acme.itsupport.rag.Retriever;
import com.acme.itsupport.rag.Triple;
import com.acme.itsupport.support.TestSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KnowledgeGraphServiceTest {

    @TempDir
    Path tempDir;
    private TicketStore tickets;
    private GraphStore store;
    private KnowledgeBase knowledgeBase;

    @BeforeEach
    void setUp() {
        tickets = new SqliteTicketStore(tempDir.resolve("t.db"), Path.of("data/tickets_seed.json"));
        store = new GraphStore(GraphData.load(Path.of("data/graph.json")), tempDir.resolve("updates.json"));
        knowledgeBase = new KnowledgeBase(Path.of("data/kb"), tempDir.resolve("uploads"));
    }

    private KnowledgeGraphService service(Optional<com.acme.itsupport.rag.TripleExtractor> extractor) {
        return new KnowledgeGraphService(store, knowledgeBase, tickets, extractor);
    }

    private static Set<String> targets(GraphView view, String from) {
        return view.edges().stream().filter(e -> e.from().equals(from)).map(GraphView.Edge::to)
                .collect(Collectors.toSet());
    }

    @Test
    void ticketsAreLinkedToMentionedEntitiesOrTheirCategory() {
        KnowledgeGraphService service = service(Optional.empty());
        GraphView view = service.view();

        assertEquals(Set.of("vpn", "connection_drops"), targets(view, "ticket:TKT-1004"));
        assertEquals(Set.of("sso", "password", "mfa"), targets(view, "ticket:TKT-1003"));

        String before = service.version();
        tickets.save("EMP1024", "email", "Outlook mailbox full", "low");
        assertNotEquals(before, service.version());
        assertTrue(service.view().nodes().stream().anyMatch(n -> n.id().equals("ticket:TKT-1005") && !n.editable()));
    }

    @Test
    void chatMentionsBecomeConversationNodesButStayOutOfRetrieval() {
        KnowledgeGraphService service = service(Optional.empty());
        service.onTurn("thread-1", "My VPN keeps disconnecting");
        service.onTurn("thread-2", "hello there");

        GraphView view = service.view();
        assertEquals(Set.of("vpn", "connection_drops"), targets(view, "chat:thread-1"));
        assertTrue(view.nodes().stream().noneMatch(n -> n.id().equals("chat:thread-2")));
        assertTrue(store.retrievalGraph().node("chat:thread-1").isEmpty());
    }

    @Test
    void uploadedArticleIsLinkedAndImmediatelyRetrievable() {
        Triple triple = new Triple("Zoom", "Component", "depends_on", "VPN", "Component");
        KnowledgeGraphService service = service(Optional.of(article -> List.of(triple)));
        Retriever live = new LiveRetriever(store, knowledgeBase, (graph, articles) -> new HybridRetriever(
                new GraphRetriever(graph, articles, tickets, 2), new KeywordRetriever(articles), 0.6, 0.4, 3));
        live.retrieve("warm up the cache");

        KbUploadResult result = service.addArticle("Zoom screen sharing fails",
                "If screen sharing freezes while on VPN, quit Zoom and reconnect.");

        assertTrue(result.linkedEntities().contains("VPN"));
        assertEquals("ok", result.llmStatus());
        GraphView view = service.view();
        assertTrue(targets(view, "zoom").containsAll(Set.of("vpn", result.nodeId())));
        assertEquals(result.articleId(), live.retrieve("zoom screen sharing").articles().get(0).id());
    }

    @Test
    void agentRecordsChatsInTheGraph() throws Exception {
        AppConfig config = TestSupport.config(tempDir);
        App.Assistant assistant = App.createAssistant(config,
                new TestSupport.ScriptedClassifier(Decision.of(Intent.CHITCHAT)),
                new TestSupport.RecordingWriter("ok"), new Metrics(), Optional.empty());

        assistant.agent().chat("t1", "I am locked out of my account");

        assertTrue(targets(assistant.knowledge().view(), "chat:t1").contains("locked_out"));
    }
}
