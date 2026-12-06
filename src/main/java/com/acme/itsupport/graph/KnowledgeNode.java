package com.acme.itsupport.graph;

import com.acme.itsupport.common.Json;
import com.acme.itsupport.domain.ToolResult;
import com.acme.itsupport.rag.RetrievalResult;
import com.acme.itsupport.rag.Retriever;
import org.bsc.langgraph4j.action.NodeAction;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.LinkedHashMap;
import java.util.Map;

/** Tool node: Graph RAG + keyword search over the knowledge base. */
public class KnowledgeNode implements NodeAction<SupportState> {

    private static final Logger LOG = LoggerFactory.getLogger(KnowledgeNode.class);
    static final String DIRECTIVE = "Answer the user's question using the knowledge base results. "
            + "If nothing relevant was found, say so and offer to raise a ticket.";

    private final Retriever retriever;

    public KnowledgeNode(Retriever retriever) {
        this.retriever = retriever;
    }

    @Override
    public Map<String, Object> apply(SupportState state) {
        // The user's own words help entity linking; the LLM's search query adds context from earlier turns.
        String searchQuery = state.decision().searchQuery();
        String query = state.lastUserMessage() + (searchQuery == null ? "" : " " + searchQuery);
        ToolResult result;
        try {
            RetrievalResult found = retriever.retrieve(query);
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("query", query);
            payload.put("linked_entities", found.entities());
            payload.put("articles", found.articles());
            payload.put("known_issues", found.knownIssues());
            result = new ToolResult("knowledge_search", true, Json.write(payload));
        } catch (RuntimeException e) {
            LOG.error("Knowledge search failed", e);
            result = new ToolResult("knowledge_search", false,
                    Json.write(Map.of("error", "Knowledge base unavailable: " + e.getMessage())));
        }
        return Map.of(SupportState.TOOL_RESULTS, state.toolResultsPlus(result),
                SupportState.DIRECTIVE, DIRECTIVE);
    }
}
