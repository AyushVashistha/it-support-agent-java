package com.acme.itsupport.rag;

/** A directed, labelled relationship: from --relation--> to. */
public record GraphEdge(String from, String relation, String to) {
}
