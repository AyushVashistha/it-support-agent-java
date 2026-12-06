package com.acme.itsupport.observe;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

/** Simple in-process counters for observability (shown in the UI and /api/metrics). */
public class Metrics {

    private final AtomicLong turns = new AtomicLong();
    private final AtomicLong totalLatencyMs = new AtomicLong();
    private final AtomicLong llmCalls = new AtomicLong();
    private final AtomicLong llmLatencyMs = new AtomicLong();
    private final AtomicLong inputTokens = new AtomicLong();
    private final AtomicLong outputTokens = new AtomicLong();
    private final AtomicLong toolCalls = new AtomicLong();
    private final AtomicLong errors = new AtomicLong();
    private final AtomicLong blockedInputs = new AtomicLong();
    private final AtomicLong blockedReplies = new AtomicLong();

    public void recordTurn(long latencyMs, int toolCallCount) {
        turns.incrementAndGet();
        totalLatencyMs.addAndGet(latencyMs);
        toolCalls.addAndGet(toolCallCount);
    }

    public void recordLlmCall(long latencyMs, Integer promptTokens, Integer completionTokens) {
        llmCalls.incrementAndGet();
        llmLatencyMs.addAndGet(latencyMs);
        inputTokens.addAndGet(promptTokens == null ? 0 : promptTokens);
        outputTokens.addAndGet(completionTokens == null ? 0 : completionTokens);
    }

    public void recordError() {
        errors.incrementAndGet();
    }

    public void recordBlockedInput() {
        blockedInputs.incrementAndGet();
    }

    public void recordBlockedReply() {
        blockedReplies.incrementAndGet();
    }

    public Map<String, Object> snapshot() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("turns", turns.get());
        m.put("avg_turn_latency_ms", average(totalLatencyMs, turns));
        m.put("llm_calls", llmCalls.get());
        m.put("avg_llm_latency_ms", average(llmLatencyMs, llmCalls));
        m.put("input_tokens", inputTokens.get());
        m.put("output_tokens", outputTokens.get());
        m.put("tool_calls", toolCalls.get());
        m.put("errors", errors.get());
        m.put("blocked_inputs", blockedInputs.get());
        m.put("blocked_replies", blockedReplies.get());
        return m;
    }

    private static long average(AtomicLong total, AtomicLong count) {
        return count.get() == 0 ? 0 : total.get() / count.get();
    }
}
