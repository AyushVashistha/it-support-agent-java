package com.acme.itsupport.common;

import java.util.Locale;

/** Turns a display name into a stable id, e.g. "Office Wi-Fi" -> "office_wi_fi". */
public final class Slug {

    private Slug() {
    }

    public static String of(String name) {
        return name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_").replaceAll("^_|_$", "");
    }
}
