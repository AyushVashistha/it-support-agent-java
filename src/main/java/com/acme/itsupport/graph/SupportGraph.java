package com.acme.itsupport.graph;

import com.acme.itsupport.domain.Intent;
import org.bsc.langgraph4j.CompileConfig;
import org.bsc.langgraph4j.CompiledGraph;
import org.bsc.langgraph4j.GraphStateException;
import org.bsc.langgraph4j.StateGraph;
import org.bsc.langgraph4j.checkpoint.MemorySaver;

import java.util.Map;

import static org.bsc.langgraph4j.StateGraph.END;
import static org.bsc.langgraph4j.StateGraph.START;
import static org.bsc.langgraph4j.action.AsyncEdgeAction.edge_async;
import static org.bsc.langgraph4j.action.AsyncNodeAction.node_async;

/**
 * The LangGraph4j workflow:
 * <pre>
 * START -> decision -(intent)-> knowledge | lookup | prepare_ticket | respond
 * prepare_ticket -(confirmed?)-> create_ticket | respond
 * knowledge, lookup, create_ticket -> respond -> END
 * </pre>
 */
public final class SupportGraph {

    public record Nodes(DecisionNode decision, KnowledgeNode knowledge, LookupNode lookup,
                        PrepareTicketNode prepareTicket, CreateTicketNode createTicket, RespondNode respond) {
    }

    private SupportGraph() {
    }

    public static CompiledGraph<SupportState> build(Nodes nodes) throws GraphStateException {
        return new StateGraph<>(SupportState.SCHEMA, SupportState::new)
                .addNode("decision", node_async(nodes.decision()))
                .addNode("knowledge", node_async(nodes.knowledge()))
                .addNode("lookup", node_async(nodes.lookup()))
                .addNode("prepare_ticket", node_async(nodes.prepareTicket()))
                .addNode("create_ticket", node_async(nodes.createTicket()))
                .addNode("respond", node_async(nodes.respond()))
                .addEdge(START, "decision")
                .addConditionalEdges("decision", edge_async(SupportGraph::routeByIntent), Map.of(
                        "knowledge", "knowledge",
                        "lookup", "lookup",
                        "prepare_ticket", "prepare_ticket",
                        "respond", "respond"))
                .addConditionalEdges("prepare_ticket", edge_async(SupportGraph::routeAfterPrepare), Map.of(
                        "create_ticket", "create_ticket",
                        "respond", "respond"))
                .addEdge("knowledge", "respond")
                .addEdge("lookup", "respond")
                .addEdge("create_ticket", "respond")
                .addEdge("respond", END)
                .compile(CompileConfig.builder()
                        .checkpointSaver(new MemorySaver())
                        .releaseThread(false) // keep each thread's state after a run so the next turn can resume it
                        .build());
    }

    static String routeByIntent(SupportState state) {
        if (!state.error().isEmpty()) {
            return "respond";
        }
        Intent intent = state.decision().intent();
        return switch (intent) {
            case KNOWLEDGE_SEARCH -> "knowledge";
            case TICKET_LOOKUP -> "lookup";
            case TICKET_CREATE -> "prepare_ticket";
            case CHITCHAT -> "respond";
        };
    }

    static String routeAfterPrepare(SupportState state) {
        return Directives.CREATE_TICKET.equals(state.directive()) ? "create_ticket" : "respond";
    }
}
