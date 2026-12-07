package io.github.winplaybox.serviceloader;

import io.github.winplaybox.serviceloader.internal.BinaryNames;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Project-specific expectations on top of the ServiceLoader and JPMS contract checks.
 *
 * @param serviceTypes            services that at least one analyzed input must declare
 * @param requiredProviders       {@code service=provider} pairs that must be declared
 * @param forbiddenProviders      {@code provider} or {@code service=provider} entries that must not be declared
 * @param allowedProviderPackages if non-empty, providers must live in one of these packages or a sub-package
 * @param duplicatePolicy         how duplicates are reported
 * @param failOn                  minimum severity that fails the check
 */
public record Policy(
        List<String> serviceTypes,
        List<String> requiredProviders,
        List<String> forbiddenProviders,
        List<String> allowedProviderPackages,
        DuplicatePolicy duplicatePolicy,
        Severity failOn) {

    /** No extra expectations; duplicates warn; errors fail. */
    public static final Policy DEFAULT = new Policy(List.of(), List.of(), List.of(), List.of(), DuplicatePolicy.WARN, Severity.ERROR);

    public Policy {
        serviceTypes = clean(serviceTypes);
        requiredProviders = clean(requiredProviders);
        forbiddenProviders = clean(forbiddenProviders);
        allowedProviderPackages = clean(allowedProviderPackages);
        Objects.requireNonNull(duplicatePolicy, "duplicatePolicy");
        Objects.requireNonNull(failOn, "failOn");
        if (failOn == Severity.INFO) {
            throw new IllegalArgumentException("failOn must be warning or error");
        }
        for (String s : serviceTypes) {
            requireName(s, "serviceTypes");
        }
        for (String p : requiredProviders) {
            requirePair(p, "requiredProviders");
        }
        for (String p : forbiddenProviders) {
            if (p.contains("=")) {
                requirePair(p, "forbiddenProviders");
            } else {
                requireName(p, "forbiddenProviders");
            }
        }
        for (String p : allowedProviderPackages) {
            requireName(p, "allowedProviderPackages");
        }
    }

    private static List<String> clean(List<String> values) {
        List<String> out = new ArrayList<>();
        if (values != null) {
            for (String v : values) {
                if (v != null && !v.isBlank()) {
                    out.add(v.trim());
                }
            }
        }
        return List.copyOf(out);
    }

    private static void requireName(String value, String field) {
        if (!BinaryNames.isValid(value)) {
            throw new IllegalArgumentException(field + ": '" + value + "' is not a valid binary name");
        }
    }

    private static void requirePair(String value, String field) {
        int eq = value.indexOf('=');
        if (eq < 0) {
            throw new IllegalArgumentException(field + ": '" + value + "' must be service=provider");
        }
        requireName(value.substring(0, eq).trim(), field);
        requireName(value.substring(eq + 1).trim(), field);
    }
}
