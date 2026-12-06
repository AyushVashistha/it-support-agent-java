package com.acme.itsupport.ai;

import com.acme.itsupport.domain.Turn;
import com.acme.itsupport.observe.Metrics;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.response.ChatResponse;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/** Writes the reply with OpenAI, grounded in the directive and tool results. */
public class OpenAiReplyWriter implements ReplyWriter {

    private static final int HISTORY_TURNS = 12;

    private final ChatModel model;
    private final Metrics metrics;

    public OpenAiReplyWriter(ChatModel model, Metrics metrics) {
        this.model = model;
        this.metrics = metrics;
    }

    @Override
    public String write(ReplyRequest request) {
        String toolResults = request.toolResults().stream()
                .map(r -> "[" + r.tool() + "] " + r.json())
                .collect(Collectors.joining("\n"));
        String system = Prompts.RESPONDER.formatted(
                request.directive(),
                request.employee().map(Object::toString).orElse("unknown"),
                toolResults.isEmpty() ? "none" : toolResults);

        List<ChatMessage> messages = new ArrayList<>();
        messages.add(SystemMessage.from(system));
        List<Turn> history = request.messages();
        for (Turn turn : history.subList(Math.max(0, history.size() - HISTORY_TURNS), history.size())) {
            messages.add(turn.isUser() ? UserMessage.from(turn.text()) : AiMessage.from(turn.text()));
        }

        long start = System.currentTimeMillis();
        ChatResponse response = model.chat(messages);
        LlmUsage.record(metrics, start, response.tokenUsage());
        return response.aiMessage().text();
    }
}
