package com.acme.itsupport.ai;

import com.acme.itsupport.observe.Metrics;
import dev.langchain4j.model.output.TokenUsage;

/** Records latency and token usage of one LLM call. */
final class LlmUsage {

    private LlmUsage() {
    }

    static void record(Metrics metrics, long startMillis, TokenUsage usage) {
        long latency = System.currentTimeMillis() - startMillis;
        if (usage == null) {
            metrics.recordLlmCall(latency, 0, 0);
        } else {
            metrics.recordLlmCall(latency, usage.inputTokenCount(), usage.outputTokenCount());
        }
    }
}
