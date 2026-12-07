package io.github.winplaybox.serviceloader;

import java.util.Locale;

/** How duplicate provider declarations and duplicate archive entries are reported. */
public enum DuplicatePolicy {
    /** Duplicates are not reported. */
    ALLOW,
    /** Duplicates are reported as warnings. */
    WARN,
    /** Duplicates are reported as errors. */
    FAIL;

    /** Parses {@code allow}, {@code warn} or {@code fail}, case-insensitively. */
    public static DuplicatePolicy parse(String value) {
        try {
            return valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("unknown duplicatePolicy '" + value + "' (expected allow, warn or fail)", e);
        }
    }
}
