package com.acme.itsupport.rag;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GraphStoreTest {

    @TempDir
    Path tempDir;
    private Path baseFile;
    private Path updatesFile;

    @BeforeEach
    void setUp() throws Exception {
        baseFile = Files.copy(Path.of("data/graph.json"), tempDir.resolve("graph.json"));
        updatesFile = tempDir.resolve("graph.updates.json");
    }

    private GraphStore open() {
        return new GraphStore(GraphData.load(baseFile), updatesFile);
    }

    @Test
    void updatesSurviveRestartAndCuratedFileIsUntouched() throws Exception {
        String original = Files.readString(baseFile);
        GraphStore store = open();
        store.addNode("Zoom", "Component", "software", List.of("zoom meetings"));
        store.addEdge("zoom", "depends on", "vpn");

        GraphData reloaded = open().merged();
        assertTrue(reloaded.nodes().stream().anyMatch(n -> n.id().equals("zoom") && "manual".equals(n.source())));
        assertTrue(reloaded.edges().stream().anyMatch(e -> e.sameAs(new GraphEdge("zoom", "depends_on", "vpn"))));
        assertEquals(original, Files.readString(baseFile));
    }

    @Test
    void removingCuratedNodeHidesItAndItsEdgesFromRetrieval() {
        GraphStore store = open();
        long before = store.retrievalVersion();
        store.removeNode("vpn");

        GraphData merged = open().merged();
        assertTrue(merged.nodes().stream().noneMatch(n -> n.id().equals("vpn")));
        assertTrue(merged.edges().stream().noneMatch(e -> e.touches("vpn")));
        assertTrue(store.retrievalGraph().node("vpn").isEmpty());
        assertTrue(store.retrievalVersion() > before);
    }

    @Test
    void addedAliasIsRecognisedByEntityLinker() {
        GraphStore store = open();
        assertTrue(new EntityLinker(store.retrievalGraph()).link("AnyConnect keeps failing").isEmpty());

        store.addAlias("vpn", "AnyConnect");

        List<GraphNode> linked = new EntityLinker(store.retrievalGraph()).link("AnyConnect keeps failing");
        assertEquals("vpn", linked.get(0).id());
    }

    @Test
    void removingAndRestoringCuratedEdge() {
        GraphStore store = open();
        store.removeEdge("vpn", "authenticates_with", "password");
        assertFalse(store.merged().edges().stream().anyMatch(e -> e.sameAs(new GraphEdge("vpn", "authenticates_with", "password"))));

        store.addEdge("vpn", "authenticates_with", "password");
        assertTrue(open().merged().edges().stream().anyMatch(e -> e.sameAs(new GraphEdge("vpn", "authenticates_with", "password"))));
    }

    @Test
    void rejectsInvalidEdits() {
        GraphStore store = open();
        assertThrows(IllegalArgumentException.class, () -> store.addNode("Thing", "Ticket", null, null));
        assertThrows(IllegalArgumentException.class, () -> store.addNode("VPN", "Component", null, null));
        assertThrows(IllegalArgumentException.class, () -> store.addEdge("vpn", "uses", "no_such_node"));
        assertThrows(IllegalArgumentException.class, () -> store.addEdge("vpn", "authenticates_with", "password"));
        assertFalse(Files.exists(updatesFile));
    }
}
