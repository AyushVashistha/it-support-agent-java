package com.acme.itsupport.web;

import com.acme.itsupport.common.Json;
import com.acme.itsupport.knowledge.KnowledgeGraphService;
import com.acme.itsupport.rag.GraphStore;
import com.fasterxml.jackson.databind.JsonNode;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * REST API for the Knowledge Graph tab.
 * <pre>
 * GET  /api/graph                 merged graph + tickets + chats (GraphView)
 * GET  /api/graph/version         change marker for polling
 * POST /api/graph/nodes           {label, type, category?, aliases?}
 * POST /api/graph/nodes/delete    {id}
 * POST /api/graph/edges           {from, relation, to}
 * POST /api/graph/edges/delete    {from, relation, to}
 * POST /api/graph/aliases         {id, alias}
 * POST /api/kb                    {title, content}
 * </pre>
 * POST bodies must be application/json (blocks simple cross-site form posts). Validation errors return 400.
 */
public class GraphApi implements WebModule {

    private static final Logger LOG = LoggerFactory.getLogger(GraphApi.class);
    private static final int MAX_BODY_BYTES = 64 * 1024;
    private static final String JSON = "application/json";

    @FunctionalInterface
    private interface Action {
        Object run(JsonNode body);
    }

    private final KnowledgeGraphService service;

    public GraphApi(KnowledgeGraphService service) {
        this.service = service;
    }

    @Override
    public void register(HttpServer server) {
        server.createContext("/api/graph", this::graph);
        server.createContext("/api/kb", ex -> post(ex, b -> service.addArticle(text(b, "title"), text(b, "content"))));
    }

    private void graph(HttpExchange ex) throws IOException {
        GraphStore store = service.store();
        String path = ex.getRequestURI().getPath();
        switch (path) {
            case "/api/graph" -> get(ex, service::view);
            case "/api/graph/version" -> get(ex, () -> Map.of("version", service.version()));
            case "/api/graph/nodes" -> post(ex, b -> store.addNode(text(b, "label"), text(b, "type"),
                    text(b, "category"), aliases(b)));
            case "/api/graph/nodes/delete" -> post(ex, b -> {
                store.removeNode(text(b, "id"));
                return Map.of("deleted", text(b, "id"));
            });
            case "/api/graph/edges" -> post(ex, b -> store.addEdge(text(b, "from"), text(b, "relation"), text(b, "to")));
            case "/api/graph/edges/delete" -> post(ex, b -> {
                store.removeEdge(text(b, "from"), text(b, "relation"), text(b, "to"));
                return Map.of("deleted", text(b, "from") + " -" + text(b, "relation") + "-> " + text(b, "to"));
            });
            case "/api/graph/aliases" -> post(ex, b -> store.addAlias(text(b, "id"), text(b, "alias")));
            default -> Http.send(ex, 404, JSON, error("Not found"));
        }
    }

    private static void get(HttpExchange ex, Supplier<Object> supplier) throws IOException {
        if (!"GET".equals(ex.getRequestMethod())) {
            Http.send(ex, 405, JSON, error("Use GET"));
            return;
        }
        Http.send(ex, 200, JSON, Json.write(supplier.get()));
    }

    private static void post(HttpExchange ex, Action action) throws IOException {
        if (!"POST".equals(ex.getRequestMethod())) {
            Http.send(ex, 405, JSON, error("Use POST"));
            return;
        }
        String contentType = ex.getRequestHeaders().getFirst("Content-Type");
        if (contentType == null || !contentType.startsWith(JSON)) {
            Http.send(ex, 415, JSON, error("Content-Type must be application/json"));
            return;
        }
        JsonNode body;
        try (InputStream in = ex.getRequestBody()) {
            byte[] bytes = in.readNBytes(MAX_BODY_BYTES + 1);
            if (bytes.length > MAX_BODY_BYTES) {
                Http.send(ex, 413, JSON, error("Request body too large"));
                return;
            }
            body = Json.MAPPER.readTree(bytes);
        } catch (IOException e) {
            Http.send(ex, 400, JSON, error("Invalid JSON body"));
            return;
        }
        try {
            Http.send(ex, 200, JSON, Json.write(action.run(body == null ? Json.MAPPER.createObjectNode() : body)));
        } catch (IllegalArgumentException e) {
            Http.send(ex, 400, JSON, error(e.getMessage()));
        } catch (RuntimeException e) {
            LOG.error("Graph API call {} failed", ex.getRequestURI(), e);
            Http.send(ex, 500, JSON, error("Internal error"));
        }
    }

    private static String text(JsonNode body, String field) {
        JsonNode value = body.path(field);
        return value.isValueNode() ? value.asText("") : "";
    }

    /** Accepts ["a", "b"] or "a, b". */
    private static List<String> aliases(JsonNode body) {
        JsonNode value = body.path("aliases");
        List<String> aliases = new ArrayList<>();
        if (value.isArray()) {
            value.forEach(v -> aliases.add(v.asText("")));
        } else if (value.isTextual()) {
            aliases.addAll(List.of(value.asText().split(",")));
        }
        return aliases;
    }

    private static String error(String message) {
        return Json.write(Map.of("error", message));
    }
}
