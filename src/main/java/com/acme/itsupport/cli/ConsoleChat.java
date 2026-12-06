package com.acme.itsupport.cli;

import com.acme.itsupport.common.Json;
import com.acme.itsupport.domain.ToolResult;
import com.acme.itsupport.graph.ChatReply;
import com.acme.itsupport.graph.SupportAgent;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.UUID;

/** Terminal chat. Commands: /reset (new conversation), /tools (toggle tool output), /metrics, /quit. */
public class ConsoleChat {

    private final SupportAgent agent;

    public ConsoleChat(SupportAgent agent) {
        this.agent = agent;
    }

    public void run() throws IOException {
        BufferedReader in = new BufferedReader(new InputStreamReader(System.in));
        String threadId = UUID.randomUUID().toString();
        boolean showTools = false;
        System.out.println("IT Support Assistant. Commands: /reset /tools /metrics /quit");
        while (true) {
            System.out.print("\nYou: ");
            String line = in.readLine();
            if (line == null || line.equals("/quit")) {
                return;
            }
            switch (line.trim()) {
                case "/reset" -> {
                    threadId = UUID.randomUUID().toString();
                    System.out.println("(new conversation)");
                }
                case "/tools" -> {
                    showTools = !showTools;
                    System.out.println("(tool output " + (showTools ? "on" : "off") + ")");
                }
                case "/metrics" -> System.out.println(Json.write(agent.metrics()));
                default -> {
                    ChatReply reply = agent.chat(threadId, line);
                    if (showTools) {
                        for (ToolResult r : reply.toolResults()) {
                            System.out.println("[tool " + r.tool() + " ok=" + r.ok() + "] " + r.json());
                        }
                    }
                    System.out.println("Assistant: " + reply.reply());
                }
            }
        }
    }
}
