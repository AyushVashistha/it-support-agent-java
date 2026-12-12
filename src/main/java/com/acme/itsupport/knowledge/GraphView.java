package com.acme.itsupport.knowledge;

import java.util.List;

/**
 * What the Knowledge Graph tab draws. {@code source}: curated, edited, manual, kb_upload, chat or tickets.
 * {@code editable} is false for nodes derived live from other data (tickets).
 */
public record GraphView(String version, List<Node> nodes, List<Edge> edges) {

    public record Node(String id, String type, String label, String category, List<String> aliases,
                       String source, boolean editable, String detail) {
    }

    public record Edge(String from, String relation, String to, String source, boolean editable) {
    }
}
