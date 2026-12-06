package com.acme.itsupport.guard;

import com.acme.itsupport.domain.ToolResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Stops the assistant from mentioning ticket IDs that did not come from a tool result (hallucinations). */
public class ReplyGuard {

    private static final Logger LOG = LoggerFactory.getLogger(ReplyGuard.class);
    private static final Pattern TICKET_ID = Pattern.compile("TKT-\\d+");
    public static final String REDACTED = "[unverified ticket ID removed]";

    /** Returns the reply with any unverified ticket ID replaced. */
    public String clean(String reply, List<ToolResult> toolResults) {
        Set<String> allowed = new HashSet<>();
        toolResults.forEach(r -> TICKET_ID.matcher(r.json()).results().forEach(m -> allowed.add(m.group())));

        Matcher matcher = TICKET_ID.matcher(reply);
        StringBuilder cleaned = new StringBuilder();
        while (matcher.find()) {
            boolean verified = allowed.contains(matcher.group());
            if (!verified) {
                LOG.warn("Removed unverified ticket ID {} from reply", matcher.group());
            }
            matcher.appendReplacement(cleaned, verified ? matcher.group() : Matcher.quoteReplacement(REDACTED));
        }
        matcher.appendTail(cleaned);
        return cleaned.toString();
    }
}
