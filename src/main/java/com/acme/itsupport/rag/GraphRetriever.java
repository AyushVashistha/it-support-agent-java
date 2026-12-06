package com.acme.itsupport.rag;

import com.acme.itsupport.data.TicketStore;
import com.acme.itsupport.domain.KbArticle;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Graph RAG retrieval:
 * 1. link entities mentioned in the query to graph nodes,
 * 2. walk the graph up to {@code maxHops} from each entity,
 * 3. score every reached article by 1 / distance (summed over entities),
 * 4. attach the path used for each article and open tickets on nearby components.
 */
public class GraphRetriever implements Retriever {

    private static final int MAX_KNOWN_ISSUES = 5;

    private final KnowledgeGraph graph;
    private final EntityLinker linker;
    private final Map<String, KbArticle> articlesById;
    private final TicketStore tickets;
    private final int maxHops;

    public GraphRetriever(KnowledgeGraph graph, List<KbArticle> articles, TicketStore tickets, int maxHops) {
        this.graph = graph;
        this.linker = new EntityLinker(graph);
        this.articlesById = articles.stream().collect(Collectors.toMap(a -> "kb:" + a.id(), Function.identity()));
        this.tickets = tickets;
        this.maxHops = maxHops;
    }

    @Override
    public RetrievalResult retrieve(String query) {
        List<GraphNode> entities = linker.link(query);
        Map<String, Double> scores = new HashMap<>();
        Map<String, GraphPath> bestPath = new HashMap<>();
        Set<String> nearbyCategories = new LinkedHashSet<>();

        for (GraphNode entity : entities) {
            for (GraphPath path : graph.shortestPaths(entity.id(), maxHops).values()) {
                GraphNode reached = graph.node(path.end()).orElseThrow();
                if (reached.isArticle() && articlesById.containsKey(reached.id())) {
                    scores.merge(reached.id(), 1.0 / path.length(), Double::sum);
                    bestPath.merge(reached.id(), path, (a, b) -> a.length() <= b.length() ? a : b);
                }
                if (path.length() <= 1 && reached.category() != null) {
                    nearbyCategories.add(reached.category());
                }
            }
        }

        List<ScoredArticle> ranked = scores.entrySet().stream()
                .sorted(Map.Entry.<String, Double>comparingByValue().reversed())
                .map(e -> toScored(e.getKey(), e.getValue(), bestPath.get(e.getKey())))
                .toList();
        List<String> entityLabels = entities.stream().map(n -> n.label() + " (" + n.type() + ")").toList();
        return new RetrievalResult(ranked, entityLabels, knownIssues(nearbyCategories));
    }

    private ScoredArticle toScored(String nodeId, double score, GraphPath path) {
        KbArticle article = articlesById.get(nodeId);
        return new ScoredArticle(article.id(), article.title(), article.content(), score, "graph",
                graph.describe(path));
    }

    private List<KnownIssue> knownIssues(Set<String> categories) {
        List<KnownIssue> issues = new ArrayList<>();
        for (String category : categories) {
            tickets.findActiveByCategory(category).forEach(t -> issues.add(
                    new KnownIssue(t.ticketId(), t.category(), t.summary(), t.status(), t.priority())));
        }
        return issues.stream()
                .sorted(Comparator.comparing(KnownIssue::ticketId).reversed())
                .limit(MAX_KNOWN_ISSUES)
                .toList();
    }
}
