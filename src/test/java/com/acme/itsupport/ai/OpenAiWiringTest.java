package com.acme.itsupport.ai;

import com.acme.itsupport.domain.Confirmation;
import com.acme.itsupport.domain.Decision;
import com.acme.itsupport.domain.Intent;
import com.acme.itsupport.domain.TicketDraft;
import com.acme.itsupport.domain.Turn;
import com.acme.itsupport.observe.Metrics;
import com.sun.net.httpserver.HttpServer;
import dev.langchain4j.model.chat.Capability;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.openai.OpenAiChatModel;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Verifies the real LangChain4j/OpenAI wiring against a local fake OpenAI endpoint. */
class OpenAiWiringTest {

    private HttpServer server;
    private final List<String> requests = new ArrayList<>();
    private String nextContent;
    private ChatModel model;

    @BeforeEach
    void startFakeOpenAi() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/chat/completions", ex -> {
            requests.add(new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            String body = """
                    {"id":"c1","object":"chat.completion","created":1,"model":"gpt-4o-mini",
                     "choices":[{"index":0,"message":{"role":"assistant","content":%s},"finish_reason":"stop"}],
                     "usage":{"prompt_tokens":120,"completion_tokens":30,"total_tokens":150}}
                    """.formatted(com.acme.itsupport.common.Json.write(nextContent));
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().set("Content-Type", "application/json");
            ex.sendResponseHeaders(200, bytes.length);
            try (OutputStream out = ex.getResponseBody()) {
                out.write(bytes);
            }
        });
        server.start();
        model = OpenAiChatModel.builder()
                .baseUrl("http://127.0.0.1:" + server.getAddress().getPort() + "/v1")
                .apiKey("test-key")
                .modelName("gpt-4o-mini")
                .maxRetries(0)
                .supportedCapabilities(Capability.RESPONSE_FORMAT_JSON_SCHEMA)
                .build();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    @Test
    void classifierSendsJsonSchemaAndParsesDecision() {
        nextContent = """
                {"intent":"TICKET_CREATE","employeeId":"EMP1024","searchQuery":null,"ticketId":null,
                 "category":"vpn","summary":"VPN drops","priority":"high","confirmation":"NONE"}""";
        Metrics metrics = new Metrics();
        Decision d = new OpenAiIntentClassifier(model, metrics).classify(new ConversationContext(
                List.of(Turn.user("raise a vpn ticket, high, I'm EMP1024")), Optional.empty(), false, TicketDraft.EMPTY));

        assertEquals(Intent.TICKET_CREATE, d.intent());
        assertEquals("EMP1024", d.employeeId());
        assertEquals(Confirmation.NONE, d.confirmation());
        String request = requests.get(0);
        assertTrue(request.contains("json_schema"), "structured output should use a JSON schema");
        assertTrue(request.contains("pending_confirmation=false"), "router prompt variables are filled");
        assertEquals(150L, (long) metrics.snapshot().get("input_tokens") + (long) metrics.snapshot().get("output_tokens"));
    }

    @Test
    void replyWriterSendsHistoryDirectiveAndToolResults() {
        nextContent = "Here is how to reset your VPN password.";
        Metrics metrics = new Metrics();
        String reply = new OpenAiReplyWriter(model, metrics).write(new ReplyRequest(
                List.of(Turn.user("hi"), Turn.assistant("hello"), Turn.user("reset vpn?")),
                "Answer from the knowledge base.", Optional.empty(),
                List.of(new com.acme.itsupport.domain.ToolResult("knowledge_search", true, "{\"articles\":[]}"))));

        assertEquals("Here is how to reset your VPN password.", reply);
        String request = requests.get(0);
        assertTrue(request.contains("DIRECTIVE: Answer from the knowledge base."));
        assertTrue(request.contains("[knowledge_search]"));
        assertEquals(1L, metrics.snapshot().get("llm_calls"));
    }
}
