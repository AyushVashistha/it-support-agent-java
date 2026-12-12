package com.acme.itsupport.rag;

import com.acme.itsupport.common.Json;
import com.acme.itsupport.common.Slug;
import com.acme.itsupport.tickets.TicketRules;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The live knowledge graph: the curated base graph (graph.json, never modified) merged with an
 * overlay of updates (graph.updates.json) - added nodes/edges/aliases and hidden curated nodes/edges.
 * Every change is saved immediately and bumps {@link #version()}.
 */
public class GraphStore {

    public static final String MANUAL = "manual";
    public static final String KB_UPLOAD = "kb_upload";
    public static final String CHAT = "chat";
    public static final String CONVERSATION = "Conversation";
    /** Node types a user may add by hand (articles come from KB uploads). */
    public static final Set<String> MANUAL_TYPES = Set.of("Component", "Symptom", "Event");

    private static final Pattern RELATION = Pattern.compile("[a-z][a-z0-9_]{0,39}");
    private static final int MAX_LABEL = 80;
    private static final int MAX_ALIAS = 60;
    private static final int MAX_ALIASES = 10;

    /** The JSON file format of graph.updates.json. */
    record Overlay(List<GraphNode> nodes, List<GraphEdge> edges, List<String> removedNodes,
                   List<GraphEdge> removedEdges) {
        Overlay {
            nodes = nodes == null ? new ArrayList<>() : new ArrayList<>(nodes);
            edges = edges == null ? new ArrayList<>() : new ArrayList<>(edges);
            removedNodes = removedNodes == null ? new ArrayList<>() : new ArrayList<>(removedNodes);
            removedEdges = removedEdges == null ? new ArrayList<>() : new ArrayList<>(removedEdges);
        }
    }

    private final GraphData base;
    private final Set<String> baseIds = new LinkedHashSet<>();
    private final Path overlayFile;
    private final Overlay overlay;
    private long version;
    private long retrievalVersion;
    private KnowledgeGraph retrievalGraph;

    public GraphStore(GraphData base, Path overlayFile) {
        this.base = base;
        base.nodes().forEach(n -> baseIds.add(n.id()));
        this.overlayFile = overlayFile;
        this.overlay = Files.exists(overlayFile) ? read(overlayFile) : new Overlay(null, null, null, null);
    }

    /** Changes on every update (used by the UI to poll for changes). */
    public synchronized long version() {
        return version;
    }

    /** Changes only when something retrieval cares about changes (not for chat nodes). */
    public synchronized long retrievalVersion() {
        return retrievalVersion;
    }

    public synchronized boolean isCurated(String id) {
        return baseIds.contains(id);
    }

    /** A curated node changed by an update (e.g. a new alias). */
    public synchronized boolean isEdited(String id) {
        return baseIds.contains(id) && overlay.nodes().stream().anyMatch(n -> n.id().equals(id));
    }

    /** Base graph minus hidden items, plus overlay items (an overlay node replaces a base node with the same id). */
    public synchronized GraphData merged() {
        Map<String, GraphNode> nodes = new LinkedHashMap<>();
        base.nodes().stream().filter(n -> !overlay.removedNodes().contains(n.id())).forEach(n -> nodes.put(n.id(), n));
        overlay.nodes().forEach(n -> nodes.put(n.id(), n));
        List<GraphEdge> edges = new ArrayList<>();
        for (GraphEdge edge : base.edges()) {
            if (!containsSame(overlay.removedEdges(), edge)) {
                addIfValid(edges, nodes, edge);
            }
        }
        overlay.edges().forEach(edge -> addIfValid(edges, nodes, edge));
        return new GraphData(new ArrayList<>(nodes.values()), edges);
    }

    /** The graph used by Graph RAG: everything except conversation nodes. Cached until the next change. */
    public synchronized KnowledgeGraph retrievalGraph() {
        if (retrievalGraph == null) {
            GraphData all = merged();
            List<GraphNode> nodes = all.nodes().stream().filter(n -> !CONVERSATION.equals(n.type())).toList();
            retrievalGraph = new KnowledgeGraph(new GraphData(nodes, all.edges()));
        }
        return retrievalGraph;
    }

    public synchronized GraphNode addNode(String label, String type, String category, List<String> aliases) {
        String cleanLabel = requireText(label, "label", MAX_LABEL);
        if (!MANUAL_TYPES.contains(type)) {
            throw new IllegalArgumentException("type must be one of " + MANUAL_TYPES);
        }
        String cleanCategory = category == null || category.isBlank() ? null : category.trim().toLowerCase(Locale.ROOT);
        if (cleanCategory != null && !TicketRules.CATEGORIES.contains(cleanCategory)) {
            throw new IllegalArgumentException("category must be one of " + TicketRules.CATEGORIES);
        }
        String id = Slug.of(cleanLabel);
        if (id.isEmpty()) {
            throw new IllegalArgumentException("label must contain letters or digits");
        }
        if (nodeIds().contains(id)) {
            throw new IllegalArgumentException("A node with id '" + id + "' already exists");
        }
        Set<String> cleanAliases = new LinkedHashSet<>();
        cleanAliases.add(cleanLabel.toLowerCase(Locale.ROOT));
        for (String alias : aliases == null ? List.<String>of() : aliases) {
            if (alias != null && !alias.isBlank()) {
                cleanAliases.add(requireText(alias, "alias", MAX_ALIAS).toLowerCase(Locale.ROOT));
            }
        }
        if (cleanAliases.size() > MAX_ALIASES) {
            throw new IllegalArgumentException("At most " + MAX_ALIASES + " aliases are allowed");
        }
        GraphNode node = new GraphNode(id, type, cleanLabel, cleanCategory, List.copyOf(cleanAliases), MANUAL);
        overlay.removedNodes().remove(id);
        overlay.nodes().add(node);
        changed(true);
        return node;
    }

    public synchronized void removeNode(String id) {
        if (!nodeIds().contains(id)) {
            throw new IllegalArgumentException("Unknown node '" + id + "'");
        }
        if (baseIds.contains(id)) {
            overlay.removedNodes().add(id);
        }
        overlay.nodes().removeIf(n -> n.id().equals(id));
        overlay.edges().removeIf(e -> e.touches(id));
        overlay.removedEdges().removeIf(e -> e.touches(id));
        changed(!id.startsWith("chat:"));
    }

    public synchronized GraphEdge addEdge(String from, String relation, String to) {
        Set<String> ids = nodeIds();
        if (!ids.contains(from) || !ids.contains(to)) {
            throw new IllegalArgumentException("Both 'from' and 'to' must be existing node ids");
        }
        if (from.equals(to)) {
            throw new IllegalArgumentException("An edge must connect two different nodes");
        }
        String cleanRelation = Slug.of(requireText(relation, "relation", 40));
        if (!RELATION.matcher(cleanRelation).matches()) {
            throw new IllegalArgumentException("relation must be snake_case, e.g. depends_on");
        }
        GraphEdge edge = new GraphEdge(from, cleanRelation, to, MANUAL);
        if (containsSame(merged().edges(), edge)) {
            throw new IllegalArgumentException("That relationship already exists");
        }
        restoreOrAdd(edge);
        changed(true);
        return edge;
    }

    public synchronized void removeEdge(String from, String relation, String to) {
        GraphEdge edge = new GraphEdge(from, relation, to);
        if (!containsSame(merged().edges(), edge)) {
            throw new IllegalArgumentException("Unknown edge " + from + " -" + relation + "-> " + to);
        }
        overlay.edges().removeIf(edge::sameAs);
        if (containsSame(base.edges(), edge)) {
            overlay.removedEdges().add(new GraphEdge(from, relation, to));
        }
        changed(!from.startsWith("chat:"));
    }

    /** Adds a synonym, so the entity linker recognises the node under another name. */
    public synchronized GraphNode addAlias(String id, String alias) {
        GraphNode node = merged().nodes().stream().filter(n -> n.id().equals(id)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown node '" + id + "'"));
        if (node.isArticle() || CONVERSATION.equals(node.type())) {
            throw new IllegalArgumentException("Aliases can only be added to entities, not " + node.type() + " nodes");
        }
        if (node.aliases().size() >= MAX_ALIASES * 2) {
            throw new IllegalArgumentException("This node already has too many aliases");
        }
        GraphNode updated = node.withAlias(requireText(alias, "alias", MAX_ALIAS));
        overlay.nodes().removeIf(n -> n.id().equals(id));
        overlay.nodes().add(updated);
        changed(true);
        return updated;
    }

    /**
     * Adds nodes and edges found by the system (KB uploads, chats) in one save.
     * Existing nodes are kept as they are; existing edges are not duplicated.
     */
    public synchronized void merge(Collection<GraphNode> nodes, Collection<GraphEdge> edges) {
        boolean anyChange = false;
        boolean affectsRetrieval = false;
        Set<String> ids = nodeIds();
        for (GraphNode node : nodes) {
            if (!ids.contains(node.id())) {
                overlay.removedNodes().remove(node.id());
                if (!baseIds.contains(node.id())) {
                    overlay.nodes().add(node);
                }
                ids.add(node.id());
                anyChange = true;
                affectsRetrieval |= !CONVERSATION.equals(node.type());
            }
        }
        List<GraphEdge> visible = merged().edges();
        for (GraphEdge edge : edges) {
            if (ids.contains(edge.from()) && ids.contains(edge.to()) && !containsSame(visible, edge)) {
                restoreOrAdd(edge);
                visible.add(edge);
                anyChange = true;
                affectsRetrieval |= !edge.from().startsWith("chat:");
            }
        }
        if (anyChange) {
            changed(affectsRetrieval);
        }
    }

    private void restoreOrAdd(GraphEdge edge) {
        if (containsSame(base.edges(), edge)) {
            overlay.removedEdges().removeIf(edge::sameAs);
        } else {
            overlay.edges().add(edge);
        }
    }

    private Set<String> nodeIds() {
        Set<String> ids = new LinkedHashSet<>();
        merged().nodes().forEach(n -> ids.add(n.id()));
        return ids;
    }

    private void changed(boolean affectsRetrieval) {
        save();
        version++;
        if (affectsRetrieval) {
            retrievalVersion++;
            retrievalGraph = null;
        }
    }

    private void save() {
        try {
            Path parent = overlayFile.toAbsolutePath().getParent();
            Files.createDirectories(parent);
            Path temp = Files.createTempFile(parent, "graph-updates", ".tmp");
            Json.MAPPER.writeValue(temp.toFile(), overlay);
            Files.move(temp, overlayFile, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            throw new IllegalStateException("Cannot save graph updates to " + overlayFile, e);
        }
    }

    private static Overlay read(Path file) {
        try {
            return Json.MAPPER.readValue(file.toFile(), Overlay.class);
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read graph updates " + file + " (fix or delete the file)", e);
        }
    }

    private static void addIfValid(List<GraphEdge> edges, Map<String, GraphNode> nodes, GraphEdge edge) {
        if (nodes.containsKey(edge.from()) && nodes.containsKey(edge.to()) && !containsSame(edges, edge)) {
            edges.add(edge);
        }
    }

    private static boolean containsSame(Collection<GraphEdge> edges, GraphEdge edge) {
        return edges.stream().anyMatch(edge::sameAs);
    }

    private static String requireText(String value, String field, int maxLength) {
        String clean = value == null ? "" : value.replaceAll("\\s+", " ").trim();
        if (clean.isEmpty()) {
            throw new IllegalArgumentException(field + " is required");
        }
        if (clean.length() > maxLength) {
            throw new IllegalArgumentException(field + " must be at most " + maxLength + " characters");
        }
        return clean;
    }
}
