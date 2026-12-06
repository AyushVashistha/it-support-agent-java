package com.acme.itsupport.graph;

/** Instructions that nodes pass to the reply writer. */
final class Directives {

    private Directives() {
    }

    static final String CREATE_TICKET = "CREATE";
    static final String ASK_EMPLOYEE_ID =
            "Ask the user for their employee ID (format EMP1024). Do not proceed until provided.";
    static final String DEFAULT =
            "Reply helpfully. If the user only gave an employee ID, greet them by name and ask how you can help.";
}
