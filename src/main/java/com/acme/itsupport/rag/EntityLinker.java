package com.acme.itsupport.rag;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** Finds graph entities mentioned in free text by matching node aliases as whole words. */
public class EntityLinker {

    private record AliasPattern(GraphNode node, Pattern pattern) {
    }

    private final List<AliasPattern> patterns = new ArrayList<>();

    public EntityLinker(KnowledgeGraph graph) {
        for (GraphNode node : graph.nodes()) {
            for (String alias : node.aliases()) {
                String regex = "(?<![a-z0-9])" + Pattern.quote(alias.toLowerCase(Locale.ROOT)) + "(?![a-z0-9])";
                patterns.add(new AliasPattern(node, Pattern.compile(regex)));
            }
        }
    }

    public List<GraphNode> link(String text) {
        String lower = text.toLowerCase(Locale.ROOT);
        return patterns.stream()
                .filter(p -> p.pattern().matcher(lower).find())
                .map(AliasPattern::node)
                .distinct()
                .toList();
    }
}
