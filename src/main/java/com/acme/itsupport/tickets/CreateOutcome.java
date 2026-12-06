package com.acme.itsupport.tickets;

import com.acme.itsupport.domain.Ticket;

/**
 * Result of a create request.
 * status: CREATED (new ticket), DUPLICATE (existing active ticket returned), REJECTED (see error).
 */
public record CreateOutcome(String status, Ticket ticket, String error) {

    public static CreateOutcome created(Ticket ticket) {
        return new CreateOutcome("CREATED", ticket, "");
    }

    public static CreateOutcome duplicate(Ticket existing) {
        return new CreateOutcome("DUPLICATE", existing, "");
    }

    public static CreateOutcome rejected(String error) {
        return new CreateOutcome("REJECTED", null, error);
    }

    public boolean ok() {
        return !"REJECTED".equals(status);
    }
}
