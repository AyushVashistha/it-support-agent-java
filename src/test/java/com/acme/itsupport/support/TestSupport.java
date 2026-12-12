package com.acme.itsupport.support;

import com.acme.itsupport.ai.ConversationContext;
import com.acme.itsupport.ai.IntentClassifier;
import com.acme.itsupport.ai.ReplyRequest;
import com.acme.itsupport.ai.ReplyWriter;
import com.acme.itsupport.config.AppConfig;
import com.acme.itsupport.domain.Decision;

import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;

/** Test helpers: config with a throw-away ticket DB and graph-update files, and scripted fakes for the LLM. */
public final class TestSupport {

    private TestSupport() {
    }

    public static AppConfig config(Path tempDir) {
        return AppConfig.load(Path.of("does-not-exist.env"),
                Map.of("TICKETS_DB", tempDir.resolve("tickets.db").toString(),
                        "GRAPH_UPDATES_FILE", tempDir.resolve("graph.updates.json").toString(),
                        "KB_UPLOADS_DIR", tempDir.resolve("kb_uploads").toString()));
    }

    /** Returns the given decisions in order, one per user message. */
    public static class ScriptedClassifier implements IntentClassifier {
        private final Deque<Decision> decisions;

        public ScriptedClassifier(Decision... decisions) {
            this.decisions = new ArrayDeque<>(List.of(decisions));
        }

        @Override
        public Decision classify(ConversationContext context) {
            return decisions.removeFirst();
        }
    }

    /** Remembers the last request and echoes the directive (or a fixed reply). */
    public static class RecordingWriter implements ReplyWriter {
        public ReplyRequest last;
        private final String fixedReply;

        public RecordingWriter() {
            this(null);
        }

        public RecordingWriter(String fixedReply) {
            this.fixedReply = fixedReply;
        }

        @Override
        public String write(ReplyRequest request) {
            last = request;
            return fixedReply != null ? fixedReply : "reply: " + request.directive();
        }
    }
}
