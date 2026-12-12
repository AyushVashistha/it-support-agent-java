package com.acme.itsupport.knowledge;

import com.acme.itsupport.common.Slug;
import com.acme.itsupport.data.KnowledgeBase;
import com.acme.itsupport.data.TicketStore;
import com.acme.itsupport.domain.KbArticle;
import com.acme.itsupport.domain.Ticket;
import com.acme.itsupport.graph.ChatObserver;
import com.acme.itsupport.rag.EntityLinker;
import com.acme.itsupport.rag.GraphData;
import com.acme.itsupport.rag.GraphEdge;
import com.acme.itsupport.rag.GraphNode;
import com.acme.itsupport.rag.GraphStore;
import com.acme.itsupport.rag.Triple;
import com.acme.itsupport.rag.TripleExtractor;
import com.acme.itsupport.tickets.TicketRules;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Node sources: curated, edited (curated + update), manual, kb_upload, chat, tickets.
 * Keeps the knowledge graph in step with the rest of the system and builds the view for the UI:
 * <ul>
 *   <li>tickets are drawn live from the ticket store and linked to the entities they mention,</li>
 *   <li>KB articles added from the UI become Article nodes linked to the entities they mention
 *       (plus LLM-extracted triples when a model is available),</li>
 *   <li>each chat becomes a Conversation node with "mentions" edges.</li>
 * </ul>
 * Manual edits go straight to {@link GraphStore}.
 */
public class KnowledgeGraphService implements ChatObserver {

    public static final String TICKET = "Ticket";
    static final String TICKETS_SOURCE = "tickets";
    private static final Logger LOG = LoggerFactory.getLogger(KnowledgeGraphService.class);

    private final GraphStore store;
    private final KnowledgeBase knowledgeBase;
    private final TicketStore tickets;
    private final Optional<TripleExtractor> extractor;

    public KnowledgeGraphService(GraphStore store, KnowledgeBase knowledgeBase, TicketStore tickets,
                                 Optional<TripleExtractor> extractor) {
        this.store = store;
        this.knowledgeBase = knowledgeBase;
        this.tickets = tickets;
        this.extractor = extractor;
    }

    public GraphStore store() {
        return store;
    }

    /** Cheap change marker for UI polling: graph, KB and ticket changes all alter it. */
    public String version() {
        return version(tickets.findAll());
    }

    public GraphView view() {
        List<Ticket> allTickets = tickets.findAll();
        GraphData merged = store.merged();
        List<GraphView.Node> nodes = new ArrayList<>();
        for (GraphNode n : merged.nodes()) {
            nodes.add(new GraphView.Node(n.id(), n.type(), n.label(), n.category(), n.aliases(),
                    sourceOf(n), true, detail(n)));
        }
        List<GraphView.Edge> edges = new ArrayList<>();
        for (GraphEdge e : merged.edges()) {
            edges.add(new GraphView.Edge(e.from(), e.relation(), e.to(),
                    e.source() == null ? "curated" : e.source(), true));
        }
        addTickets(allTickets, merged, nodes, edges);
        return new GraphView(version(allTickets), nodes, edges);
    }

    public KbUploadResult addArticle(String title, String content) {
        KbArticle article = knowledgeBase.add(title, content);
        String articleId = "kb:" + article.id();
        EntityLinker linker = new EntityLinker(store.retrievalGraph());
        List<GraphNode> nodes = new ArrayList<>();
        nodes.add(new GraphNode(articleId, "Article", article.title(), null, List.of(), GraphStore.KB_UPLOAD));
        Set<GraphEdge> edges = new LinkedHashSet<>();
        List<String> linked = new ArrayList<>();
        for (GraphNode entity : entities(linker, article.content())) {
            edges.add(new GraphEdge(entity.id(), "documented_in", articleId, GraphStore.KB_UPLOAD));
            linked.add(entity.label());
        }
        int before = edges.size();
        String llmStatus = extractTriples(article, articleId, linker, nodes, edges);
        store.merge(nodes, edges);
        LOG.info("Added article {} linked to {} entities", article.id(), linked.size());
        return new KbUploadResult(article.id(), articleId, article.title(), linked, edges.size() - before, llmStatus);
    }

    @Override
    public void onTurn(String threadId, String userMessage) {
        List<GraphNode> mentioned = entities(new EntityLinker(store.retrievalGraph()), userMessage);
        if (mentioned.isEmpty()) {
            return;
        }
        String safeThread = threadId.replaceAll("[^A-Za-z0-9_-]", "");
        safeThread = safeThread.substring(0, Math.min(safeThread.length(), 40));
        String id = "chat:" + (safeThread.isEmpty() ? "default" : safeThread);
        GraphNode conversation = new GraphNode(id, GraphStore.CONVERSATION,
                "Chat " + safeThread.substring(0, Math.min(safeThread.length(), 8)), null, List.of(), GraphStore.CHAT);
        List<GraphEdge> edges = mentioned.stream()
                .map(n -> new GraphEdge(id, "mentions", n.id(), GraphStore.CHAT)).toList();
        store.merge(List.of(conversation), edges);
    }

    private String extractTriples(KbArticle article, String articleId, EntityLinker linker,
                                  List<GraphNode> nodes, Set<GraphEdge> edges) {
        if (extractor.isEmpty()) {
            return "skipped (no LLM configured)";
        }
        try {
            Map<String, GraphNode> known = new LinkedHashMap<>();
            store.merged().nodes().forEach(n -> known.put(n.id(), n));
            for (Triple t : extractor.get().extract(article)) {
                String from = entityId(t.subject(), t.subjectType(), linker, known, nodes);
                String to = entityId(t.object(), t.objectType(), linker, known, nodes);
                String relation = Slug.of(t.relation() == null ? "" : t.relation());
                if (from == null || to == null || from.equals(to)) {
                    continue;
                }
                edges.add(new GraphEdge(from, relation.isEmpty() ? "related_to" : relation, to, GraphStore.KB_UPLOAD));
                edges.add(new GraphEdge(from, "documented_in", articleId, GraphStore.KB_UPLOAD));
                edges.add(new GraphEdge(to, "documented_in", articleId, GraphStore.KB_UPLOAD));
            }
            return "ok";
        } catch (RuntimeException e) {
            LOG.warn("LLM triple extraction failed for {}: {}", article.id(), e.getMessage());
            return "failed (" + e.getClass().getSimpleName() + "); linked by aliases only";
        }
    }

    /** Reuses an existing node when the name matches one (by id or alias); otherwise creates a new entity. */
    private static String entityId(String name, String type, EntityLinker linker, Map<String, GraphNode> known,
                                   List<GraphNode> nodes) {
        if (name == null || name.isBlank()) {
            return null;
        }
        String id = Slug.of(name);
        if (known.containsKey(id)) {
            return id;
        }
        List<GraphNode> linked = entities(linker, name);
        if (!linked.isEmpty()) {
            return linked.get(0).id();
        }
        String cleanType = GraphStore.MANUAL_TYPES.contains(type) ? type : "Component";
        String category = TicketRules.CATEGORIES.contains(id) ? id : null;
        GraphNode node = new GraphNode(id, cleanType, name.trim(), category,
                List.of(name.trim().toLowerCase(Locale.ROOT)), GraphStore.KB_UPLOAD);
        known.put(id, node);
        nodes.add(node);
        return id;
    }

    private static List<GraphNode> entities(EntityLinker linker, String text) {
        return linker.link(text).stream().filter(n -> !n.isArticle()).toList();
    }

    /** Each ticket links to the entities its summary mentions, or else to the components of its category. */
    private void addTickets(List<Ticket> allTickets, GraphData merged, List<GraphView.Node> nodes,
                            List<GraphView.Edge> edges) {
        EntityLinker linker = new EntityLinker(store.retrievalGraph());
        for (Ticket t : allTickets) {
            String id = "ticket:" + t.ticketId();
            nodes.add(new GraphView.Node(id, TICKET, t.ticketId(), t.category(), List.of(), TICKETS_SOURCE, false,
                    t.summary() + " · " + t.status() + " · " + t.priority() + " priority · " + t.category()));
            List<String> targets = entities(linker, t.summary()).stream().map(GraphNode::id).toList();
            if (targets.isEmpty()) {
                targets = merged.nodes().stream()
                        .filter(n -> "Component".equals(n.type()) && t.category().equals(n.category()))
                        .map(GraphNode::id).toList();
            }
            targets.forEach(target -> edges.add(new GraphView.Edge(id, "reported_for", target, TICKETS_SOURCE, false)));
        }
    }

    private String sourceOf(GraphNode n) {
        if (n.source() != null) {
            return n.source();
        }
        return store.isEdited(n.id()) ? "edited" : "curated";
    }

    private static String detail(GraphNode n) {
        if (n.isArticle()) {
            return "KB article " + n.id().substring(n.id().indexOf(':') + 1);
        }
        if (GraphStore.CONVERSATION.equals(n.type())) {
            return "A chat thread; edges show the entities the user mentioned (message text is not stored)";
        }
        return n.aliases().isEmpty() ? "" : "Recognised as: " + String.join(", ", n.aliases());
    }

    private String version(List<Ticket> allTickets) {
        return store.version() + "-" + knowledgeBase.version() + "-" + Integer.toHexString(allTickets.hashCode());
    }
}
