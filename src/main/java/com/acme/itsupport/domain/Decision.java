package com.acme.itsupport.domain;

import dev.langchain4j.model.output.structured.Description;

import java.io.Serializable;

/** Structured output of the router (decision) node. */
public record Decision(
        @Description("What the user wants with their LATEST message") Intent intent,
        @Description("Employee ID like EMP1024, only if the user stated it, else null") String employeeId,
        @Description("Short IT-issue search query for the knowledge base, else null") String searchQuery,
        @Description("Ticket ID like TKT-1001 if mentioned, else null") String ticketId,
        @Description("Ticket category: vpn, email, laptop, network, software, access or other; else null") String category,
        @Description("Short problem description for a ticket, else null") String summary,
        @Description("low, medium or high, only if the user stated or clearly implied it; else null") String priority,
        @Description("Answer to a pending 'create this ticket?' question: YES, NO, or NONE") Confirmation confirmation)
        implements Serializable {

    public Decision {
        intent = intent == null ? Intent.CHITCHAT : intent;
        confirmation = confirmation == null ? Confirmation.NONE : confirmation;
    }

    public static Decision of(Intent intent) {
        return new Decision(intent, null, null, null, null, null, null, Confirmation.NONE);
    }
}
