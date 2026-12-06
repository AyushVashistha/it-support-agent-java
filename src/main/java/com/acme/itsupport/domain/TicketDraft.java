package com.acme.itsupport.domain;

import java.io.Serializable;

/** A ticket being collected from the user. Fields may be blank until the user provides them. */
public record TicketDraft(String employeeId, String category, String summary, String priority)
        implements Serializable {

    public static final TicketDraft EMPTY = new TicketDraft("", "", "", "");

    /** Returns a copy where every non-blank argument replaces the current value. */
    public TicketDraft merge(String newEmployeeId, String newCategory, String newSummary, String newPriority) {
        return new TicketDraft(
                pick(newEmployeeId, employeeId),
                pick(lower(newCategory), category),
                pick(newSummary, summary),
                pick(lower(newPriority), priority));
    }

    public boolean isEmpty() {
        return equals(EMPTY);
    }

    private static String pick(String candidate, String current) {
        return candidate == null || candidate.isBlank() ? current : candidate.trim();
    }

    private static String lower(String value) {
        return value == null ? null : value.toLowerCase();
    }
}
