package com.acme.itsupport.graph;

import com.acme.itsupport.domain.Decision;
import com.acme.itsupport.domain.Employee;
import com.acme.itsupport.domain.Intent;
import com.acme.itsupport.domain.TicketDraft;
import com.acme.itsupport.domain.ToolResult;
import com.acme.itsupport.domain.Turn;
import org.bsc.langgraph4j.state.AgentState;
import org.bsc.langgraph4j.state.Channel;
import org.bsc.langgraph4j.state.Channels;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Shared state of the LangGraph workflow. It is saved per conversation thread by the checkpointer,
 * so the employee, ticket draft and pending confirmation survive across turns.
 */
public class SupportState extends AgentState {

    public static final String MESSAGES = "messages";
    public static final String EMPLOYEE = "employee";
    public static final String DECISION = "decision";
    public static final String DRAFT = "draft";
    public static final String AWAITING_CONFIRMATION = "awaitingConfirmation";
    public static final String TOOL_RESULTS = "toolResults";
    public static final String DIRECTIVE = "directive";
    public static final String ERROR = "error";

    /** Messages are appended (duplicates allowed, e.g. the user can say "yes" twice); other keys are replaced. */
    public static final Map<String, Channel<?>> SCHEMA =
            Map.of(MESSAGES, Channels.<Turn>appenderWithDuplicate(ArrayList::new));

    public SupportState(Map<String, Object> data) {
        super(data);
    }

    public List<Turn> messages() {
        return this.<List<Turn>>value(MESSAGES).orElse(List.of());
    }

    public String lastUserMessage() {
        List<Turn> turns = messages();
        for (int i = turns.size() - 1; i >= 0; i--) {
            if (turns.get(i).isUser()) {
                return turns.get(i).text();
            }
        }
        return "";
    }

    public Optional<Employee> employee() {
        return value(EMPLOYEE);
    }

    public Decision decision() {
        return this.<Decision>value(DECISION).orElse(Decision.of(Intent.CHITCHAT));
    }

    public TicketDraft draft() {
        return this.<TicketDraft>value(DRAFT).orElse(TicketDraft.EMPTY);
    }

    public boolean awaitingConfirmation() {
        return this.<Boolean>value(AWAITING_CONFIRMATION).orElse(false);
    }

    public List<ToolResult> toolResults() {
        return this.<List<ToolResult>>value(TOOL_RESULTS).orElse(List.of());
    }

    /** Same tool results plus one more (state values are treated as immutable). */
    public List<ToolResult> toolResultsPlus(ToolResult result) {
        List<ToolResult> all = new ArrayList<>(toolResults());
        all.add(result);
        return all;
    }

    public String directive() {
        return this.<String>value(DIRECTIVE).orElse("");
    }

    public String error() {
        return this.<String>value(ERROR).orElse("");
    }
}
