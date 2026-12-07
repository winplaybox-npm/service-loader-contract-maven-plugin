package io.github.winplaybox.serviceloader;

/**
 * Stable rule identifiers. IDs never change meaning between releases; new rules get new IDs.
 * Rules marked {@link #incomplete()} mean part of the input could not be analyzed, so the
 * result must not be treated as a pass.
 */
public enum Rule {
    SLC001("archive-unreadable", Severity.ERROR, true),
    SLC002("archive-unsafe-entry-name", Severity.ERROR, false),
    SLC003("archive-duplicate-entry", Severity.WARNING, false),
    SLC004("archive-limit-exceeded", Severity.ERROR, true),
    SLC005("class-file-unreadable", Severity.ERROR, true),
    SLC100("descriptor-not-utf8", Severity.ERROR, false),
    SLC101("descriptor-invalid-service-name", Severity.ERROR, false),
    SLC102("descriptor-invalid-provider-name", Severity.ERROR, false),
    SLC103("descriptor-duplicate-provider", Severity.WARNING, false),
    SLC104("descriptor-empty", Severity.WARNING, false),
    SLC105("descriptor-ignored-location", Severity.WARNING, false),
    SLC200("service-type-missing", Severity.ERROR, false),
    SLC201("provider-class-missing", Severity.ERROR, false),
    SLC202("provider-not-public", Severity.ERROR, false),
    SLC203("provider-not-instantiable", Severity.ERROR, false),
    SLC204("provider-not-assignable", Severity.ERROR, false),
    SLC205("provider-no-public-noarg-constructor", Severity.ERROR, false),
    SLC206("type-hierarchy-unresolved", Severity.WARNING, true),
    SLC300("module-provider-not-in-module", Severity.ERROR, false),
    SLC301("module-provider-method-invalid", Severity.ERROR, false),
    SLC302("module-uses-service-missing", Severity.ERROR, false),
    SLC310("module-provider-not-in-descriptor", Severity.WARNING, false),
    SLC311("descriptor-provider-not-in-module", Severity.WARNING, false),
    SLC400("duplicate-provider-across-artifacts", Severity.WARNING, false),
    SLC401("bundled-provider-not-registered", Severity.ERROR, false),
    SLC500("required-provider-missing", Severity.ERROR, false),
    SLC501("forbidden-provider-present", Severity.ERROR, false),
    SLC502("provider-package-not-allowed", Severity.ERROR, false),
    SLC503("expected-service-missing", Severity.ERROR, false);

    private final String slug;
    private final Severity defaultSeverity;
    private final boolean incomplete;

    Rule(String slug, Severity defaultSeverity, boolean incomplete) {
        this.slug = slug;
        this.defaultSeverity = defaultSeverity;
        this.incomplete = incomplete;
    }

    /** Short kebab-case name, e.g. {@code provider-class-missing}. */
    public String slug() {
        return slug;
    }

    /** Severity used unless a policy (for example {@link DuplicatePolicy}) overrides it. */
    public Severity defaultSeverity() {
        return defaultSeverity;
    }

    /** Whether a finding of this rule means the analysis is incomplete. */
    public boolean incomplete() {
        return incomplete;
    }
}
