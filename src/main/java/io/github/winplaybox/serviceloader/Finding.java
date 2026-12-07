package io.github.winplaybox.serviceloader;

import java.util.Comparator;
import java.util.Objects;

/**
 * One rule violation or observation.
 *
 * @param rule     the rule that produced it
 * @param severity effective severity
 * @param artifact display name of the analyzed input (never an absolute path)
 * @param location entry path, entry path with line number, or class/module name
 * @param message  human-readable explanation
 */
public record Finding(Rule rule, Severity severity, String artifact, String location, String message) {

    /** Deterministic report order. */
    public static final Comparator<Finding> ORDER = Comparator.comparing(Finding::artifact)
            .thenComparing(f -> f.rule().name())
            .thenComparing(Finding::location)
            .thenComparing(Finding::message)
            .thenComparing(Finding::severity);

    public Finding {
        Objects.requireNonNull(rule, "rule");
        Objects.requireNonNull(severity, "severity");
        Objects.requireNonNull(artifact, "artifact");
        Objects.requireNonNull(location, "location");
        Objects.requireNonNull(message, "message");
    }
}
