package com.acme.itsupport.rag;

import dev.langchain4j.model.output.structured.Description;

/** A (subject, relation, object) fact extracted from an article by the LLM. */
public record Triple(
        @Description("Entity name, e.g. VPN") String subject,
        @Description("Component, Symptom or Event") String subjectType,
        @Description("snake_case relation, e.g. affects, authenticates_with, can_cause") String relation,
        @Description("Entity name, e.g. Corporate password") String object,
        @Description("Component, Symptom or Event") String objectType) {
}
