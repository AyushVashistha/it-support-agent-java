package com.acme.itsupport.ai;

import com.acme.itsupport.domain.Decision;
import com.acme.itsupport.domain.Employee;
import com.acme.itsupport.domain.Turn;
import com.acme.itsupport.observe.Metrics;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.service.AiServices;
import dev.langchain4j.service.Result;
import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;
import dev.langchain4j.service.V;

import java.util.List;
import java.util.stream.Collectors;

/** Intent classification with OpenAI structured output (JSON schema generated from {@link Decision}). */
public class OpenAiIntentClassifier implements IntentClassifier {

    private static final int HISTORY_TURNS = 12;

    interface Router {
        @SystemMessage(Prompts.ROUTER)
        Result<Decision> decide(@UserMessage String conversation,
                                @V("employee") String employee,
                                @V("pending") boolean pending,
                                @V("draft") String draft);
    }

    private final Router router;
    private final Metrics metrics;

    public OpenAiIntentClassifier(ChatModel model, Metrics metrics) {
        this.router = AiServices.create(Router.class, model);
        this.metrics = metrics;
    }

    @Override
    public Decision classify(ConversationContext context) {
        long start = System.currentTimeMillis();
        Result<Decision> result = router.decide(
                transcript(context.messages()),
                context.employee().map(Employee::toString).orElse("unknown"),
                context.awaitingConfirmation(),
                context.draft().toString());
        LlmUsage.record(metrics, start, result.tokenUsage());
        return result.content();
    }

    static String transcript(List<Turn> messages) {
        List<Turn> recent = messages.subList(Math.max(0, messages.size() - HISTORY_TURNS), messages.size());
        return recent.stream()
                .map(t -> (t.isUser() ? "User: " : "Assistant: ") + t.text())
                .collect(Collectors.joining("\n"));
    }
}
