package com.acme.itsupport.web;

import com.acme.itsupport.common.Json;
import com.acme.itsupport.graph.SupportAgent;
import com.fasterxml.jackson.databind.JsonNode;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.Executors;

/**
 * Minimal web UI using the JDK's built-in HTTP server.
 * GET / (chat page), POST /api/chat {threadId, message}, GET /api/metrics, GET /api/health.
 */
public class ChatServer {

    private static final Logger LOG = LoggerFactory.getLogger(ChatServer.class);

    private final SupportAgent agent;
    private final HttpServer server;

    public ChatServer(SupportAgent agent, int port) throws IOException {
        this.agent = agent;
        this.server = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
        server.createContext("/", this::page);
        server.createContext("/api/chat", this::chat);
        server.createContext("/api/metrics", ex -> send(ex, 200, "application/json", Json.write(agent.metrics())));
        server.createContext("/api/health", ex -> send(ex, 200, "application/json", "{\"status\":\"ok\"}"));
        server.setExecutor(Executors.newFixedThreadPool(4));
    }

    public void start() {
        server.start();
        LOG.info("IT Support Assistant running at http://localhost:{}", server.getAddress().getPort());
    }

    public void stop() {
        server.stop(0);
    }

    private void page(HttpExchange ex) throws IOException {
        if (!ex.getRequestURI().getPath().equals("/")) {
            send(ex, 404, "text/plain", "Not found");
            return;
        }
        try (InputStream in = ChatServer.class.getResourceAsStream("/web/index.html")) {
            send(ex, 200, "text/html; charset=utf-8", new String(in.readAllBytes(), StandardCharsets.UTF_8));
        }
    }

    private void chat(HttpExchange ex) throws IOException {
        if (!"POST".equals(ex.getRequestMethod())) {
            send(ex, 405, "text/plain", "Use POST");
            return;
        }
        try {
            JsonNode body = Json.MAPPER.readTree(ex.getRequestBody());
            String threadId = body.path("threadId").asText("default");
            String message = body.path("message").asText("");
            send(ex, 200, "application/json", Json.write(agent.chat(threadId, message)));
        } catch (IOException e) {
            send(ex, 400, "application/json", Json.write(Map.of("error", "Invalid JSON body")));
        }
    }

    private static void send(HttpExchange ex, int status, String contentType, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", contentType);
        ex.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = ex.getResponseBody()) {
            out.write(bytes);
        }
    }
}
