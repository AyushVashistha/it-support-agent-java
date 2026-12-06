package com.acme.itsupport.domain;

/** A knowledge-base article loaded from data/kb/*.md. The id is the file name. */
public record KbArticle(String id, String title, String content) {
}
