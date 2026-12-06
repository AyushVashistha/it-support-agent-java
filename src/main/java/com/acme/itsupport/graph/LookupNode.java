package com.acme.itsupport.graph;

import com.acme.itsupport.common.Json;
import com.acme.itsupport.data.TicketStore;
import com.acme.itsupport.domain.Employee;
import com.acme.itsupport.domain.Ticket;
import com.acme.itsupport.domain.ToolResult;
import org.bsc.langgraph4j.action.NodeAction;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Tool node: looks up tickets by ticket ID or by the known employee. */
public class LookupNode implements NodeAction<SupportState> {

    private static final Logger LOG = LoggerFactory.getLogger(LookupNode.class);
    static final String DIRECTIVE = "Report the ticket(s) found with ID, summary, status and priority. "
            + "If none were found, say so; do not invent tickets.";

    private final TicketStore tickets;

    public LookupNode(TicketStore tickets) {
        this.tickets = tickets;
    }

    @Override
    public Map<String, Object> apply(SupportState state) {
        Optional<Employee> employee = state.employee();
        String ticketId = state.decision().ticketId();
        boolean hasTicketId = ticketId != null && !ticketId.isBlank();
        if (employee.isEmpty() && !hasTicketId) {
            return Map.of(SupportState.DIRECTIVE, Directives.ASK_EMPLOYEE_ID);
        }
        ToolResult result;
        try {
            List<Ticket> found = hasTicketId ? findOne(ticketId, employee) : tickets.findByEmployee(employee.get().employeeId());
            result = new ToolResult("ticket_lookup", true, Json.write(Map.of("tickets", found)));
        } catch (RuntimeException e) {
            LOG.error("Ticket lookup failed", e);
            result = new ToolResult("ticket_lookup", false, Json.write(Map.of("error", "Ticket database error")));
        }
        return Map.of(SupportState.TOOL_RESULTS, state.toolResultsPlus(result),
                SupportState.DIRECTIVE, DIRECTIVE);
    }

    /** A ticket ID lookup only returns the ticket if it belongs to the known employee (privacy). */
    private List<Ticket> findOne(String ticketId, Optional<Employee> employee) {
        return tickets.findById(ticketId)
                .filter(t -> employee.isEmpty() || t.employeeId().equals(employee.get().employeeId()))
                .map(List::of)
                .orElse(List.of());
    }
}
