package com.acme.itsupport.cli;

import com.acme.itsupport.common.Json;
import com.acme.itsupport.data.EmployeeDirectory;
import com.acme.itsupport.data.TicketStore;
import com.acme.itsupport.domain.TicketDraft;
import com.acme.itsupport.rag.RetrievalResult;
import com.acme.itsupport.rag.Retriever;
import com.acme.itsupport.tickets.TicketService;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Runs the tools (no LLM, no API key) on sample inputs and prints their JSON output. */
public class ToolsDemo {

    private static final List<String> QUESTIONS = List.of(
            "I keep getting locked out",
            "How do I reset my VPN password?",
            "I changed my password and now Outlook stopped syncing",
            "VPN keeps disconnecting");

    private final Retriever retriever;
    private final TicketStore tickets;
    private final TicketService ticketService;

    public ToolsDemo(Retriever retriever, TicketStore tickets, EmployeeDirectory employees) {
        this.retriever = retriever;
        this.tickets = tickets;
        this.ticketService = new TicketService(tickets, employees);
    }

    public String run() {
        Map<String, Object> out = new LinkedHashMap<>();
        for (String question : QUESTIONS) {
            RetrievalResult r = retriever.retrieve(question);
            Map<String, Object> summary = new LinkedHashMap<>();
            summary.put("linked_entities", r.entities());
            summary.put("articles", r.articles().stream().map(a -> Map.of(
                    "title", a.title(), "score", a.score(), "found_by", a.foundBy(), "graph_path", a.graphPath())).toList());
            summary.put("known_issues", r.knownIssues());
            out.put("knowledge_search: " + question, summary);
        }
        out.put("ticket_lookup: EMP1024", tickets.findByEmployee("EMP1024"));
        out.put("ticket_create: EMP1027 vpn (new)",
                ticketService.create(new TicketDraft("EMP1027", "vpn", "VPN disconnects every few minutes", "high")));
        out.put("ticket_create: EMP1026 vpn (duplicate)",
                ticketService.create(new TicketDraft("EMP1026", "vpn", "VPN keeps dropping again", "high")));
        out.put("ticket_create: missing fields",
                ticketService.create(new TicketDraft("EMP1027", "", "vpn", "urgent")));
        return Json.write(out);
    }
}
