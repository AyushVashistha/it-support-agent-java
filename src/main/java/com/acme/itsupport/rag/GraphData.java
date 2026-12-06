package com.acme.itsupport.rag;

import com.acme.itsupport.common.Json;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/** The JSON file format of the knowledge graph (data/graph.json). */
public record GraphData(List<GraphNode> nodes, List<GraphEdge> edges) {

    public static GraphData load(Path file) {
        try {
            return Json.MAPPER.readValue(file.toFile(), GraphData.class);
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read knowledge graph " + file, e);
        }
    }

    public void save(Path file) {
        try {
            Json.MAPPER.writeValue(file.toFile(), this);
        } catch (IOException e) {
            throw new IllegalStateException("Cannot write knowledge graph " + file, e);
        }
    }
}
