package io.github.winplaybox.serviceloader;

import io.github.winplaybox.serviceloader.internal.Json;
import java.util.List;

/**
 * Result of an analysis. Findings are sorted with {@link Finding#ORDER}; text and JSON output are
 * byte-for-byte deterministic for the same input.
 *
 * @param artifacts  analyzed inputs, sorted by name
 * @param findings   sorted findings
 * @param failOn     minimum severity that counts as a violation
 */
public record Report(List<ArtifactSummary> artifacts, List<Finding> findings, Severity failOn) {

    /** Exit code: no violations and complete analysis. */
    public static final int EXIT_OK = 0;
    /** Exit code: at least one contract or policy violation at or above {@code failOn}. */
    public static final int EXIT_VIOLATION = 1;
    /** Exit code: invalid input or incomplete analysis, and no violation. */
    public static final int EXIT_INCOMPLETE = 2;

    /**
     * Per-input summary.
     *
     * @param name                 display name
     * @param module               JPMS module name, or {@code null}
     * @param services             number of distinct services declared (descriptors and {@code provides})
     * @param providerDeclarations number of service/provider pairs declared
     */
    public record ArtifactSummary(String name, String module, int services, int providerDeclarations) {
    }

    public Report {
        artifacts = List.copyOf(artifacts);
        findings = findings.stream().sorted(Finding.ORDER).toList();
    }

    /** Whether any finding marks the analysis as incomplete. */
    public boolean complete() {
        return findings.stream().noneMatch(f -> f.rule().incomplete());
    }

    /** Number of findings that count as violations. */
    public long violations() {
        return findings.stream().filter(this::isViolation).count();
    }

    private boolean isViolation(Finding f) {
        return !f.rule().incomplete() && f.severity().compareTo(failOn) >= 0;
    }

    /** {@code fail}, {@code incomplete} or {@code pass}. */
    public String status() {
        return switch (exitCode()) {
            case EXIT_VIOLATION -> "fail";
            case EXIT_INCOMPLETE -> "incomplete";
            default -> "pass";
        };
    }

    /** 1 if there is a violation, otherwise 2 if the analysis is incomplete, otherwise 0. */
    public int exitCode() {
        if (violations() > 0) {
            return EXIT_VIOLATION;
        }
        return complete() ? EXIT_OK : EXIT_INCOMPLETE;
    }

    private long count(Severity s) {
        return findings.stream().filter(f -> f.severity() == s).count();
    }

    /** Human-readable report, one finding per line. */
    public String toText() {
        StringBuilder sb = new StringBuilder();
        sb.append("service-loader-contract: ").append(status().toUpperCase(java.util.Locale.ROOT))
                .append(" (exit ").append(exitCode()).append(")\n");
        for (ArtifactSummary a : artifacts) {
            sb.append("  analyzed ").append(a.name());
            if (a.module() != null) {
                sb.append(" (module ").append(a.module()).append(')');
            }
            sb.append(": ").append(a.services()).append(" service(s), ")
                    .append(a.providerDeclarations()).append(" provider declaration(s)\n");
        }
        for (Finding f : findings) {
            sb.append(f.severity().name()).append(' ').append(f.rule().name()).append(' ').append(f.rule().slug())
                    .append(" [").append(f.artifact()).append(']');
            if (!f.location().isEmpty()) {
                sb.append(' ').append(f.location());
            }
            sb.append(": ").append(f.message()).append('\n');
        }
        sb.append(count(Severity.ERROR)).append(" error(s), ").append(count(Severity.WARNING)).append(" warning(s), ")
                .append(count(Severity.INFO)).append(" info; analysis ").append(complete() ? "complete" : "INCOMPLETE")
                .append('\n');
        return sb.toString();
    }

    /** Deterministic JSON report (schema version 1). */
    public String toJson() {
        StringBuilder sb = new StringBuilder();
        sb.append("{\n");
        sb.append("  \"schemaVersion\": 1,\n");
        sb.append("  \"status\": ").append(Json.quote(status())).append(",\n");
        sb.append("  \"exitCode\": ").append(exitCode()).append(",\n");
        sb.append("  \"complete\": ").append(complete()).append(",\n");
        sb.append("  \"failOn\": ").append(Json.quote(failOn.id())).append(",\n");
        sb.append("  \"summary\": {\"errors\": ").append(count(Severity.ERROR))
                .append(", \"warnings\": ").append(count(Severity.WARNING))
                .append(", \"info\": ").append(count(Severity.INFO))
                .append(", \"violations\": ").append(violations()).append("},\n");
        sb.append("  \"artifacts\": [");
        for (int i = 0; i < artifacts.size(); i++) {
            ArtifactSummary a = artifacts.get(i);
            sb.append(i == 0 ? "\n" : ",\n");
            sb.append("    {\"name\": ").append(Json.quote(a.name()))
                    .append(", \"module\": ").append(a.module() == null ? "null" : Json.quote(a.module()))
                    .append(", \"services\": ").append(a.services())
                    .append(", \"providerDeclarations\": ").append(a.providerDeclarations()).append('}');
        }
        sb.append(artifacts.isEmpty() ? "],\n" : "\n  ],\n");
        sb.append("  \"findings\": [");
        for (int i = 0; i < findings.size(); i++) {
            Finding f = findings.get(i);
            sb.append(i == 0 ? "\n" : ",\n");
            sb.append("    {\"rule\": ").append(Json.quote(f.rule().name()))
                    .append(", \"name\": ").append(Json.quote(f.rule().slug()))
                    .append(", \"severity\": ").append(Json.quote(f.severity().id()))
                    .append(", \"incomplete\": ").append(f.rule().incomplete())
                    .append(", \"artifact\": ").append(Json.quote(f.artifact()))
                    .append(", \"location\": ").append(Json.quote(f.location()))
                    .append(", \"message\": ").append(Json.quote(f.message())).append('}');
        }
        sb.append(findings.isEmpty() ? "]\n" : "\n  ]\n");
        sb.append("}\n");
        return sb.toString();
    }
}
