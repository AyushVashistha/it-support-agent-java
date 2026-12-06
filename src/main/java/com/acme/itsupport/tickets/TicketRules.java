package com.acme.itsupport.tickets;

import com.acme.itsupport.domain.TicketDraft;

import java.util.ArrayList;
import java.util.List;

/** Validation rules for new tickets. */
public final class TicketRules {

    public static final List<String> CATEGORIES =
            List.of("vpn", "email", "laptop", "network", "software", "access", "other");
    public static final List<String> PRIORITIES = List.of("low", "medium", "high");
    private static final int MIN_SUMMARY_LENGTH = 10;

    private TicketRules() {
    }

    /** Names of fields that are missing or invalid; empty when the draft is complete. */
    public static List<String> problems(TicketDraft draft) {
        List<String> problems = new ArrayList<>();
        if (draft.employeeId().isBlank()) {
            problems.add("employee_id");
        }
        if (!CATEGORIES.contains(draft.category())) {
            problems.add("category");
        }
        if (draft.summary().length() < MIN_SUMMARY_LENGTH) {
            problems.add("summary");
        }
        if (!PRIORITIES.contains(draft.priority())) {
            problems.add("priority");
        }
        return problems;
    }
}
