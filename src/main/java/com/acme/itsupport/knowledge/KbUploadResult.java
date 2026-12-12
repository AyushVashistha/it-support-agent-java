package com.acme.itsupport.knowledge;

import java.util.List;

/** Outcome of adding an article from the UI: what was saved and how it was connected to the graph. */
public record KbUploadResult(String articleId, String nodeId, String title, List<String> linkedEntities,
                             int llmEdges, String llmStatus) {
}
