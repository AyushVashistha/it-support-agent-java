package com.acme.itsupport.rag;

import com.acme.itsupport.domain.KbArticle;

import java.util.List;

/** Extracts knowledge-graph triples from an article (implemented by an LLM). */
public interface TripleExtractor {

    List<Triple> extract(KbArticle article);
}
