package com.acme.itsupport.rag;

import com.acme.itsupport.domain.KbArticle;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Classic BM25 keyword ranking over the knowledge-base articles. */
public class KeywordRetriever implements Retriever {

    private static final double K1 = 1.5;
    private static final double B = 0.75;
    private static final Set<String> STOPWORDS = Set.of("how", "do", "i", "my", "the", "a", "an", "to", "is",
            "not", "on", "in", "of", "and", "can", "me", "it", "for", "with", "since", "now", "after", "keeps");

    private final List<KbArticle> articles;
    private final List<List<String>> tokenizedDocs;
    private final double averageLength;

    public KeywordRetriever(List<KbArticle> articles) {
        this.articles = articles;
        this.tokenizedDocs = articles.stream().map(a -> tokenize(a.content())).toList();
        this.averageLength = tokenizedDocs.stream().mapToInt(List::size).average().orElse(1);
    }

    @Override
    public RetrievalResult retrieve(String query) {
        List<String> terms = tokenize(query);
        List<ScoredArticle> scored = new ArrayList<>();
        for (int i = 0; i < articles.size(); i++) {
            double score = score(terms, tokenizedDocs.get(i));
            if (score > 0) {
                KbArticle a = articles.get(i);
                scored.add(new ScoredArticle(a.id(), a.title(), a.content(), score, "keyword", ""));
            }
        }
        scored.sort(Comparator.comparingDouble(ScoredArticle::score).reversed());
        return RetrievalResult.articlesOnly(scored);
    }

    private double score(List<String> terms, List<String> doc) {
        double score = 0;
        for (String term : terms) {
            long tf = doc.stream().filter(term::equals).count();
            if (tf == 0) {
                continue;
            }
            long docsWithTerm = tokenizedDocs.stream().filter(d -> d.contains(term)).count();
            double idf = Math.log(1 + (articles.size() - docsWithTerm + 0.5) / (docsWithTerm + 0.5));
            score += idf * tf * (K1 + 1) / (tf + K1 * (1 - B + B * doc.size() / averageLength));
        }
        return score;
    }

    static List<String> tokenize(String text) {
        return Arrays.stream(text.toLowerCase(Locale.ROOT).split("[^a-z0-9]+"))
                .filter(t -> !t.isEmpty() && !STOPWORDS.contains(t))
                .toList();
    }
}
