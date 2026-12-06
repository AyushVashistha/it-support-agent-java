package com.acme.itsupport.rag;

import com.acme.itsupport.domain.KbArticle;
import com.acme.itsupport.tickets.TicketRules;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Builds a knowledge graph from articles using a {@link TripleExtractor}.
 * Every entity found in an article also gets a "documented_in" edge to that article.
 */
public class GraphBuilder {

    private static final Logger LOG = LoggerFactory.getLogger(GraphBuilder.class);

    private final TripleExtractor extractor;

    public GraphBuilder(TripleExtractor extractor) {
        this.extractor = extractor;
    }

    public GraphData build(List<KbArticle> articles) {
        Map<String, GraphNode> nodes = new LinkedHashMap<>();
        Set<GraphEdge> edges = new LinkedHashSet<>();
        for (KbArticle article : articles) {
            String articleId = "kb:" + article.id();
            nodes.put(articleId, new GraphNode(articleId, "Article", article.title(), null, List.of()));
            List<Triple> triples = extractor.extract(article);
            LOG.info("{}: {} triples", article.id(), triples.size());
            for (Triple t : triples) {
                String from = addEntity(nodes, t.subject(), t.subjectType());
                String to = addEntity(nodes, t.object(), t.objectType());
                edges.add(new GraphEdge(from, t.relation(), to));
                edges.add(new GraphEdge(from, "documented_in", articleId));
                edges.add(new GraphEdge(to, "documented_in", articleId));
            }
        }
        return new GraphData(new ArrayList<>(nodes.values()), new ArrayList<>(edges));
    }

    private static String addEntity(Map<String, GraphNode> nodes, String name, String type) {
        String id = slug(name);
        String category = TicketRules.CATEGORIES.contains(id) ? id : null;
        nodes.putIfAbsent(id, new GraphNode(id, type, name, category, List.of(name.toLowerCase(Locale.ROOT))));
        return id;
    }

    static String slug(String name) {
        return name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_").replaceAll("^_|_$", "");
    }
}
