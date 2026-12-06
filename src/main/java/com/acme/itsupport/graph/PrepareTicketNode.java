package com.acme.itsupport.graph;

import com.acme.itsupport.domain.Confirmation;
import com.acme.itsupport.domain.Decision;
import com.acme.itsupport.domain.TicketDraft;
import com.acme.itsupport.tickets.TicketRules;
import org.bsc.langgraph4j.action.NodeAction;

import java.util.List;
import java.util.Map;

/**
 * Human-in-the-loop step before creating a ticket:
 * collect missing fields, then ask "yes/no", and only then allow creation.
 */
public class PrepareTicketNode implements NodeAction<SupportState> {

    @Override
    public Map<String, Object> apply(SupportState state) {
        if (state.employee().isEmpty()) {
            return Map.of(SupportState.DIRECTIVE, Directives.ASK_EMPLOYEE_ID,
                    SupportState.AWAITING_CONFIRMATION, false);
        }
        Decision d = state.decision();
        TicketDraft draft = state.draft().merge(state.employee().get().employeeId(),
                d.category(), d.summary(), d.priority());

        List<String> missing = TicketRules.problems(draft);
        if (!missing.isEmpty()) {
            return update(draft, false, "Ask the user to provide these missing ticket fields: "
                    + String.join(", ", missing) + ". Valid categories: " + TicketRules.CATEGORIES
                    + "; priorities: " + TicketRules.PRIORITIES + ".");
        }
        if (state.awaitingConfirmation() && d.confirmation() == Confirmation.NO) {
            return update(TicketDraft.EMPTY, false, "Acknowledge that the ticket was NOT created.");
        }
        if (state.awaitingConfirmation() && d.confirmation() == Confirmation.YES) {
            return update(draft, false, Directives.CREATE_TICKET);
        }
        return update(draft, true, "Show this ticket draft and ask the user to confirm (yes/no) before "
                + "creating it: category=" + draft.category() + ", priority=" + draft.priority()
                + ", summary=\"" + draft.summary() + "\".");
    }

    private static Map<String, Object> update(TicketDraft draft, boolean awaiting, String directive) {
        return Map.of(SupportState.DRAFT, draft,
                SupportState.AWAITING_CONFIRMATION, awaiting,
                SupportState.DIRECTIVE, directive);
    }
}
