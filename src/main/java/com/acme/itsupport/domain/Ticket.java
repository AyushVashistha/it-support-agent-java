package com.acme.itsupport.domain;

import java.io.Serializable;

public record Ticket(String ticketId, String employeeId, String category, String summary,
                     String priority, String status, String createdAt) implements Serializable {

    public boolean isActive() {
        return "Open".equals(status) || "In Progress".equals(status);
    }
}
