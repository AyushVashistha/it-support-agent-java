package com.acme.itsupport.ai;

import com.acme.itsupport.domain.KbArticle;
import com.acme.itsupport.observe.Metrics;
import com.acme.itsupport.rag.Triple;
import com.acme.itsupport.rag.TripleExtractor;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.service.AiServices;
import dev.langchain4j.service.Result;
import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;

import java.util.List;

/** Uses the LLM to extract knowledge-graph triples from an article (structured output). */
public class OpenAiTripleExtractor implements TripleExtractor {

    public record ExtractedTriples(List<Triple> triples) {
    }

    interface Extractor {
        @SystemMessage(Prompts.TRIPLES)
        Result<ExtractedTriples> extract(@UserMessage String article);
    }

    private final Extractor extractor;
    private final Metrics metrics;

    public OpenAiTripleExtractor(ChatModel model, Metrics metrics) {
        this.extractor = AiServices.create(Extractor.class, model);
        this.metrics = metrics;
    }

    @Override
    public List<Triple> extract(KbArticle article) {
        long start = System.currentTimeMillis();
        Result<ExtractedTriples> result = extractor.extract(article.content());
        LlmUsage.record(metrics, start, result.tokenUsage());
        List<Triple> triples = result.content().triples();
        return triples == null ? List.of() : triples;
    }
}
