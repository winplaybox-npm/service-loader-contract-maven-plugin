package io.github.winplaybox.serviceloader;

/** Severity of a {@link Finding}. Ordered from least to most severe. */
public enum Severity {
    INFO,
    WARNING,
    ERROR;

    /** Lower-case name used in reports and configuration. */
    public String id() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }

    /** Parses {@code info}, {@code warning} or {@code error}, case-insensitively. */
    public static Severity parse(String value) {
        for (Severity s : values()) {
            if (s.name().equalsIgnoreCase(value.trim())) {
                return s;
            }
        }
        throw new IllegalArgumentException("unknown severity '" + value + "' (expected info, warning or error)");
    }
}
