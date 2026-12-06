package com.acme.itsupport.graph;

import com.acme.itsupport.ai.ConversationContext;
import com.acme.itsupport.ai.IntentClassifier;
import com.acme.itsupport.common.Json;
import com.acme.itsupport.data.EmployeeDirectory;
import com.acme.itsupport.domain.Decision;
import com.acme.itsupport.domain.Employee;
import com.acme.itsupport.domain.Intent;
import com.acme.itsupport.domain.ToolResult;
import org.bsc.langgraph4j.action.NodeAction;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Router node: asks the LLM for the intent and resolves the employee (kept in state across turns). */
public class DecisionNode implements NodeAction<SupportState> {

    private static final Logger LOG = LoggerFactory.getLogger(DecisionNode.class);
    private static final Pattern EMPLOYEE_ID = Pattern.compile("\\bEMP\\d{3,6}\\b", Pattern.CASE_INSENSITIVE);

    private final IntentClassifier classifier;
    private final EmployeeDirectory employees;

    public DecisionNode(IntentClassifier classifier, EmployeeDirectory employees) {
        this.classifier = classifier;
        this.employees = employees;
    }

    @Override
    public Map<String, Object> apply(SupportState state) {
        Decision decision;
        try {
            decision = classifier.classify(new ConversationContext(
                    state.messages(), state.employee(), state.awaitingConfirmation(), state.draft()));
        } catch (Exception e) {
            LOG.error("Intent classification failed", e);
            return Map.of(SupportState.ERROR, "The language model is unavailable right now.");
        }

        Map<String, Object> update = new HashMap<>();
        List<ToolResult> results = new ArrayList<>();
        Optional<String> mentionedId = findEmployeeId(decision.employeeId())
                .or(() -> findEmployeeId(state.lastUserMessage()));
        boolean isNewId = mentionedId.isPresent()
                && !state.employee().map(Employee::employeeId).equals(mentionedId);
        if (isNewId) {
            Optional<Employee> found = employees.findById(mentionedId.get());
            if (found.isPresent()) {
                update.put(SupportState.EMPLOYEE, found.get());
            } else {
                results.add(new ToolResult("employee_lookup", false,
                        Json.write(Map.of("error", "No employee found with ID " + mentionedId.get()))));
            }
        }

        // Any other topic cancels a pending "create this ticket?" question.
        boolean stillAwaiting = state.awaitingConfirmation() && decision.intent() == Intent.TICKET_CREATE;
        update.put(SupportState.DECISION, decision);
        update.put(SupportState.AWAITING_CONFIRMATION, stillAwaiting);
        update.put(SupportState.TOOL_RESULTS, results);
        LOG.info("intent={} employee={}", decision.intent(),
                update.getOrDefault(SupportState.EMPLOYEE, state.employee().orElse(null)));
        return update;
    }

    private static Optional<String> findEmployeeId(String text) {
        if (text == null) {
            return Optional.empty();
        }
        Matcher m = EMPLOYEE_ID.matcher(text);
        return m.find() ? Optional.of(m.group().toUpperCase()) : Optional.empty();
    }
}
