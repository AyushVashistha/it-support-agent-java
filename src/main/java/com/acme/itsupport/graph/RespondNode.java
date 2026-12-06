package com.acme.itsupport.graph;

import com.acme.itsupport.ai.ReplyRequest;
import com.acme.itsupport.ai.ReplyWriter;
import com.acme.itsupport.domain.Turn;
import com.acme.itsupport.guard.ReplyGuard;
import com.acme.itsupport.observe.Metrics;
import org.bsc.langgraph4j.action.NodeAction;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;

/** Final node: writes the reply with the LLM and passes it through the output guard. */
public class RespondNode implements NodeAction<SupportState> {

    private static final Logger LOG = LoggerFactory.getLogger(RespondNode.class);

    private final ReplyWriter writer;
    private final ReplyGuard guard;
    private final Metrics metrics;

    public RespondNode(ReplyWriter writer, ReplyGuard guard, Metrics metrics) {
        this.writer = writer;
        this.guard = guard;
        this.metrics = metrics;
    }

    @Override
    public Map<String, Object> apply(SupportState state) {
        if (!state.error().isEmpty()) {
            metrics.recordError();
            return reply("Sorry, something went wrong: " + state.error() + " Please try again in a moment.");
        }
        String directive = state.directive().isEmpty() ? Directives.DEFAULT : state.directive();
        String text;
        try {
            text = writer.write(new ReplyRequest(state.messages(), directive, state.employee(), state.toolResults()));
        } catch (Exception e) {
            LOG.error("Reply generation failed", e);
            metrics.recordError();
            return reply("Sorry, I couldn't generate a response right now. Please try again.");
        }
        String safe = guard.clean(text, state.toolResults());
        if (!safe.equals(text)) {
            metrics.recordBlockedReply();
        }
        return reply(safe);
    }

    private static Map<String, Object> reply(String text) {
        return Map.of(SupportState.MESSAGES, Turn.assistant(text));
    }
}
