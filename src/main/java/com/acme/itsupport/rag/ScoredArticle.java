package com.acme.itsupport.rag;

/**
 * A retrieved article. {@code foundBy} is "graph", "keyword" or "graph+keyword".
 * {@code graphPath} explains how the graph reached the article ("" when found by keyword only).
 */
public record ScoredArticle(String id, String title, String content, double score, String foundBy,
                            String graphPath) {

    public ScoredArticle withScore(double newScore) {
        return new ScoredArticle(id, title, content, newScore, foundBy, graphPath);
    }

    /** Merges the same article found by two retrievers. */
    public ScoredArticle combine(ScoredArticle other) {
        String path = graphPath.isEmpty() ? other.graphPath : graphPath;
        return new ScoredArticle(id, title, content, score + other.score, foundBy + "+" + other.foundBy, path);
    }
}
