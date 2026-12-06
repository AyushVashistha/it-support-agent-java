package com.acme.itsupport.rag;

import java.util.List;

/** What the retriever found: ranked articles, linked graph entities, and known open issues. */
public record RetrievalResult(List<ScoredArticle> articles, List<String> entities, List<KnownIssue> knownIssues) {

    public static RetrievalResult articlesOnly(List<ScoredArticle> articles) {
        return new RetrievalResult(articles, List.of(), List.of());
    }
}
