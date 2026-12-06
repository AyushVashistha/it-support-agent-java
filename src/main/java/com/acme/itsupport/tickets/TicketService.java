package com.acme.itsupport.tickets;

import com.acme.itsupport.data.EmployeeDirectory;
import com.acme.itsupport.data.TicketStore;
import com.acme.itsupport.domain.Ticket;
import com.acme.itsupport.domain.TicketDraft;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.Optional;

/** Business rules for creating tickets: validation, known employee, no duplicate active ticket. */
public class TicketService {

    private static final Logger LOG = LoggerFactory.getLogger(TicketService.class);

    private final TicketStore store;
    private final EmployeeDirectory employees;

    public TicketService(TicketStore store, EmployeeDirectory employees) {
        this.store = store;
        this.employees = employees;
    }

    public CreateOutcome create(TicketDraft draft) {
        List<String> problems = TicketRules.problems(draft);
        if (!problems.isEmpty()) {
            return CreateOutcome.rejected("Missing or invalid fields: " + String.join(", ", problems));
        }
        if (employees.findById(draft.employeeId()).isEmpty()) {
            return CreateOutcome.rejected("Unknown employee " + draft.employeeId());
        }
        Optional<Ticket> duplicate = findActiveDuplicate(draft);
        if (duplicate.isPresent()) {
            LOG.info("Duplicate ticket request; existing {}", duplicate.get().ticketId());
            return CreateOutcome.duplicate(duplicate.get());
        }
        Ticket ticket = store.save(draft.employeeId(), draft.category(), draft.summary(), draft.priority());
        LOG.info("Created ticket {} for {}", ticket.ticketId(), ticket.employeeId());
        return CreateOutcome.created(ticket);
    }

    private Optional<Ticket> findActiveDuplicate(TicketDraft draft) {
        return store.findByEmployee(draft.employeeId()).stream()
                .filter(Ticket::isActive)
                .filter(t -> t.category().equals(draft.category()))
                .findFirst();
    }
}
