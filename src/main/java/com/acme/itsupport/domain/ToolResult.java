package com.acme.itsupport.domain;

import java.io.Serializable;

/**
 * Output of one tool call. {@code json} holds the tool payload so it can be shown in the UI
 * and passed to the LLM exactly as retrieved.
 */
public record ToolResult(String tool, boolean ok, String json) implements Serializable {
}
