package com.acme.itsupport.graph;

import com.acme.itsupport.common.Json;
import com.acme.itsupport.domain.TicketDraft;
import com.acme.itsupport.domain.ToolResult;
import com.acme.itsupport.tickets.CreateOutcome;
import com.acme.itsupport.tickets.TicketService;
import org.bsc.langgraph4j.action.NodeAction;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;

/** Tool node: creates the confirmed ticket (validation and duplicate check happen in TicketService). */
public class CreateTicketNode implements NodeAction<SupportState> {

    private static final Logger LOG = LoggerFactory.getLogger(CreateTicketNode.class);

    private final TicketService tickets;

    public CreateTicketNode(TicketService tickets) {
        this.tickets = tickets;
    }

    @Override
    public Map<String, Object> apply(SupportState state) {
        TicketDraft draft = state.draft();
        CreateOutcome outcome;
        try {
            outcome = tickets.create(draft);
        } catch (RuntimeException e) {
            LOG.error("Ticket creation failed", e);
            outcome = CreateOutcome.rejected("Ticket database error");
        }
        return Map.of(
                SupportState.TOOL_RESULTS, state.toolResultsPlus(new ToolResult("ticket_create", outcome.ok(), Json.write(outcome))),
                SupportState.DRAFT, outcome.ok() ? TicketDraft.EMPTY : draft,
                SupportState.DIRECTIVE, directiveFor(outcome));
    }

    private static String directiveFor(CreateOutcome outcome) {
        return switch (outcome.status()) {
            case "CREATED" -> "Confirm the ticket was created and share the ticket ID, status and priority.";
            case "DUPLICATE" -> "An active ticket in the same category already exists, so no new ticket was "
                    + "created. Share the existing ticket's details.";
            default -> "Tell the user the ticket could not be created and why; do not claim it was created.";
        };
    }
}
