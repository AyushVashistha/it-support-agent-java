package com.acme.itsupport.rag;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Combines Graph RAG and BM25 keyword scores (each normalised to 0..1) with configurable weights,
 * so questions with no known entity still get keyword results.
 */
public class HybridRetriever implements Retriever {

    private final Retriever graph;
    private final Retriever keyword;
    private final double graphWeight;
    private final double keywordWeight;
    private final int topK;

    public HybridRetriever(Retriever graph, Retriever keyword, double graphWeight, double keywordWeight, int topK) {
        this.graph = graph;
        this.keyword = keyword;
        this.graphWeight = graphWeight;
        this.keywordWeight = keywordWeight;
        this.topK = topK;
    }

    @Override
    public RetrievalResult retrieve(String query) {
        RetrievalResult fromGraph = graph.retrieve(query);
        RetrievalResult fromKeyword = keyword.retrieve(query);

        Map<String, ScoredArticle> merged = new LinkedHashMap<>();
        addWeighted(merged, fromGraph.articles(), graphWeight);
        addWeighted(merged, fromKeyword.articles(), keywordWeight);

        List<ScoredArticle> top = merged.values().stream()
                .sorted(Comparator.comparingDouble(ScoredArticle::score).reversed())
                .limit(topK)
                .map(a -> a.withScore(round(a.score())))
                .toList();
        return new RetrievalResult(top, fromGraph.entities(), fromGraph.knownIssues());
    }

    private static void addWeighted(Map<String, ScoredArticle> merged, List<ScoredArticle> articles, double weight) {
        double max = articles.stream().mapToDouble(ScoredArticle::score).max().orElse(1);
        for (ScoredArticle a : articles) {
            merged.merge(a.id(), a.withScore(weight * a.score() / max), ScoredArticle::combine);
        }
    }

    private static double round(double value) {
        return Math.round(value * 1000) / 1000.0;
    }
}
