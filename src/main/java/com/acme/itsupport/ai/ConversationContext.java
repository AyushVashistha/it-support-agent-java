package com.acme.itsupport.ai;

import com.acme.itsupport.domain.Employee;
import com.acme.itsupport.domain.TicketDraft;
import com.acme.itsupport.domain.Turn;

import java.util.List;
import java.util.Optional;

/** Everything the intent classifier needs to read the latest user message in context. */
public record ConversationContext(List<Turn> messages, Optional<Employee> employee,
                                  boolean awaitingConfirmation, TicketDraft draft) {
}
