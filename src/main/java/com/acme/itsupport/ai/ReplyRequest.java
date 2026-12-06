package com.acme.itsupport.ai;

import com.acme.itsupport.domain.Employee;
import com.acme.itsupport.domain.ToolResult;
import com.acme.itsupport.domain.Turn;

import java.util.List;
import java.util.Optional;

/** Input for writing the assistant reply: the chat, what to do (directive) and the facts (tool results). */
public record ReplyRequest(List<Turn> messages, String directive, Optional<Employee> employee,
                           List<ToolResult> toolResults) {
}
