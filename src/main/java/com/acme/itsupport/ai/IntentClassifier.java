package com.acme.itsupport.ai;

import com.acme.itsupport.domain.Decision;

/** Decides what the user wants and extracts structured fields from their message. */
public interface IntentClassifier {

    Decision classify(ConversationContext context);
}
