package com.acme.itsupport.rag;

/** An active ticket on a related component (employee details intentionally left out). */
public record KnownIssue(String ticketId, String category, String summary, String status, String priority) {
}
