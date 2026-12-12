package com.acme.itsupport.graph;

import com.acme.itsupport.domain.Turn;
import com.acme.itsupport.guard.InputGuard;
import com.acme.itsupport.observe.Metrics;
import org.bsc.langgraph4j.CompiledGraph;
import org.bsc.langgraph4j.RunnableConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Entry point used by the web and console UIs: guard the input, run the graph for a thread, return the reply. */
public class SupportAgent {

    private static final Logger LOG = LoggerFactory.getLogger(SupportAgent.class);

    private final CompiledGraph<SupportState> graph;
    private final InputGuard inputGuard;
    private final Metrics metrics;
    private final ChatObserver observer;

    public SupportAgent(CompiledGraph<SupportState> graph, InputGuard inputGuard, Metrics metrics) {
        this(graph, inputGuard, metrics, ChatObserver.NONE);
    }

    public SupportAgent(CompiledGraph<SupportState> graph, InputGuard inputGuard, Metrics metrics,
                        ChatObserver observer) {
        this.graph = graph;
        this.inputGuard = inputGuard;
        this.metrics = metrics;
        this.observer = observer;
    }

    public ChatReply chat(String threadId, String message) {
        Optional<String> rejection = inputGuard.check(message);
        if (rejection.isPresent()) {
            metrics.recordBlockedInput();
            LOG.warn("Blocked input on thread {}", threadId);
            return new ChatReply(rejection.get(), List.of(), "", false);
        }
        long start = System.currentTimeMillis();
        try {
            Map<String, Object> input = Map.of(
                    SupportState.MESSAGES, Turn.user(message.trim()),
                    SupportState.TOOL_RESULTS, List.of(),
                    SupportState.DIRECTIVE, "",
                    SupportState.ERROR, "");
            SupportState state = graph.invoke(input, RunnableConfig.builder().threadId(threadId).build())
                    .orElseThrow();
            metrics.recordTurn(System.currentTimeMillis() - start, state.toolResults().size());
            List<Turn> messages = state.messages();
            String employee = state.employee().map(e -> e.name() + " (" + e.employeeId() + ")").orElse("");
            notifyObserver(threadId, message);
            return new ChatReply(messages.get(messages.size() - 1).text(), state.toolResults(), employee,
                    state.awaitingConfirmation());
        } catch (RuntimeException e) {
            LOG.error("Graph execution failed", e);
            metrics.recordError();
            return new ChatReply("Sorry, something went wrong while handling your request.", List.of(), "", false);
        }
    }

    private void notifyObserver(String threadId, String message) {
        try {
            observer.onTurn(threadId, message);
        } catch (RuntimeException e) {
            LOG.warn("Chat observer failed; the reply is unaffected", e);
        }
    }

    public Map<String, Object> metrics() {
        return metrics.snapshot();
    }
}
