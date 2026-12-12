package com.acme.itsupport.graph;

/** Notified after every successfully handled user message (e.g. to update the knowledge graph). */
@FunctionalInterface
public interface ChatObserver {

    ChatObserver NONE = (threadId, userMessage) -> { };

    void onTurn(String threadId, String userMessage);
}
