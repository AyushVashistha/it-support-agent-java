package com.acme.itsupport.domain;

import java.io.Serializable;

/** One chat message. Role is "user" or "assistant". */
public record Turn(String role, String text) implements Serializable {

    public static Turn user(String text) {
        return new Turn("user", text);
    }

    public static Turn assistant(String text) {
        return new Turn("assistant", text);
    }

    public boolean isUser() {
        return "user".equals(role);
    }
}
