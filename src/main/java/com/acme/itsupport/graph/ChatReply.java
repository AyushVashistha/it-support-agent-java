package com.acme.itsupport.graph;

import com.acme.itsupport.domain.ToolResult;

import java.util.List;

/** What the UI shows after one user message. {@code employee} is "" until the user is identified. */
public record ChatReply(String reply, List<ToolResult> toolResults, String employee, boolean awaitingConfirmation) {
}
