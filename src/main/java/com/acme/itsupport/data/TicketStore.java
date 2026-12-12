package com.acme.itsupport.data;

import com.acme.itsupport.domain.Ticket;

import java.util.List;
import java.util.Optional;

/** Persistence for support tickets. */
public interface TicketStore {

    Optional<Ticket> findById(String ticketId);

    List<Ticket> findByEmployee(String employeeId);

    /** Open or In Progress tickets in a category, newest first. */
    List<Ticket> findActiveByCategory(String category);

    /** Every ticket, oldest first (used to draw tickets in the knowledge graph view). */
    List<Ticket> findAll();

    /** Saves a new ticket and returns it with its generated ID. */
    Ticket save(String employeeId, String category, String summary, String priority);
}
