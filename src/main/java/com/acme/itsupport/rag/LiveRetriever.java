package com.acme.itsupport.rag;

import com.acme.itsupport.data.KnowledgeBase;
import com.acme.itsupport.domain.KbArticle;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

/**
 * A retriever that always reflects the latest graph and knowledge base: when either changes,
 * the underlying retriever is rebuilt (cheap for a KB of this size).
 */
public class LiveRetriever implements Retriever {

    /** Builds a retriever for one snapshot of the graph and articles. */
    @FunctionalInterface
    public interface Factory {
        Retriever create(KnowledgeGraph graph, List<KbArticle> articles);
    }

    private static final Logger LOG = LoggerFactory.getLogger(LiveRetriever.class);

    private final GraphStore graphs;
    private final KnowledgeBase knowledgeBase;
    private final Factory factory;
    private long graphVersion = -1;
    private long kbVersion = -1;
    private Retriever current;

    public LiveRetriever(GraphStore graphs, KnowledgeBase knowledgeBase, Factory factory) {
        this.graphs = graphs;
        this.knowledgeBase = knowledgeBase;
        this.factory = factory;
    }

    @Override
    public RetrievalResult retrieve(String query) {
        return current().retrieve(query);
    }

    private synchronized Retriever current() {
        long g = graphs.retrievalVersion();
        long k = knowledgeBase.version();
        if (current == null || g != graphVersion || k != kbVersion) {
            KnowledgeGraph graph = graphs.retrievalGraph();
            List<KbArticle> articles = knowledgeBase.articles();
            current = factory.create(graph, articles);
            graphVersion = g;
            kbVersion = k;
            LOG.info("Retriever ready: {} articles, {} graph nodes / {} edges",
                    articles.size(), graph.nodes().size(), graph.edgeCount());
        }
        return current;
    }
}
