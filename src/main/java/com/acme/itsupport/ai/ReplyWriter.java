package com.acme.itsupport.ai;

/** Writes the final natural-language answer grounded in tool results. */
public interface ReplyWriter {

    String write(ReplyRequest request);
}
