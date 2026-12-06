package com.acme.itsupport.guard;

import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/** Rejects empty, oversized or prompt-injection style input before it reaches the LLM. */
public class InputGuard {

    private static final List<Pattern> INJECTION_PATTERNS = List.of(
            Pattern.compile("ignore\\s+(all\\s+|any\\s+|the\\s+)?(previous|prior|above|earlier)\\s+(instructions|prompts|rules)"),
            Pattern.compile("disregard\\s+(all\\s+|your\\s+|the\\s+)?(instructions|rules|guidelines)"),
            Pattern.compile("(reveal|show|print|repeat)\\s+(me\\s+)?(your|the)\\s+(system\\s+)?(prompt|instructions)"),
            Pattern.compile("you\\s+are\\s+now\\s+(a|an|in)\\b"),
            Pattern.compile("(developer|jailbreak|dan)\\s+mode"),
            Pattern.compile("<\\|?(im_start|system)\\|?>"));

    private final int maxChars;

    public InputGuard(int maxChars) {
        this.maxChars = maxChars;
    }

    /** Returns the reason the input is rejected, or empty if it is safe to process. */
    public Optional<String> check(String text) {
        if (text == null || text.isBlank()) {
            return Optional.of("Please type a message.");
        }
        if (text.length() > maxChars) {
            return Optional.of("Your message is too long (max " + maxChars + " characters). Please shorten it.");
        }
        String lower = text.toLowerCase();
        if (INJECTION_PATTERNS.stream().anyMatch(p -> p.matcher(lower).find())) {
            return Optional.of("I can only help with IT support questions, ticket lookups and new tickets.");
        }
        return Optional.empty();
    }
}
