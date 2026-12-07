package io.github.winplaybox.serviceloader;

import io.github.winplaybox.serviceloader.internal.ArchiveContent;
import io.github.winplaybox.serviceloader.internal.ArchiveReader;
import io.github.winplaybox.serviceloader.internal.BinaryNames;
import io.github.winplaybox.serviceloader.internal.Bytecode;
import io.github.winplaybox.serviceloader.internal.ClassIndex;
import io.github.winplaybox.serviceloader.internal.ClassModel;
import io.github.winplaybox.serviceloader.internal.DescriptorParser;
import io.github.winplaybox.serviceloader.internal.ModuleModel;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Static ServiceLoader/JPMS contract analysis. Inputs are only read as bytes; no class from the
 * inputs is ever loaded, linked or initialized and nothing is sent over the network.
 */
public final class Analyzer {
    private static final String SERVICES = "META-INF/services/";

    private final Policy policy;
    private final Limits limits;

    public Analyzer(Policy policy, Limits limits) {
        this.policy = policy;
        this.limits = limits;
    }

    /**
     * Analyzes {@code artifacts}. {@code classpath} entries are only used to resolve types and to
     * find descriptors of bundled dependencies; they are not checked themselves.
     */
    public Report analyze(List<Input> artifacts, List<Input> classpath) {
        ArchiveReader reader = new ArchiveReader(limits, policy.duplicatePolicy());
        List<Finding> findings = new ArrayList<>();
        List<Loaded> analyzed = new ArrayList<>();
        for (Input in : artifacts.stream().sorted(Comparator.comparing(Input::name)).toList()) {
            ArchiveContent content = reader.read(in.name(), in.path());
            findings.addAll(content.findings());
            analyzed.add(new Loaded(content, models(content, findings, true)));
        }
        List<Loaded> deps = new ArrayList<>();
        for (Input in : classpath) {
            ArchiveContent content = reader.read(in.name(), in.path());
            deps.add(new Loaded(content, models(content, findings, false)));
        }

        Map<String, ClassModel> dependencyClasses = new HashMap<>();
        Map<String, Set<String>> dependencyDescriptors = new TreeMap<>();
        for (Loaded d : deps) {
            ClassIndex.putAll(dependencyClasses, d.models);
            d.content.descriptors().forEach((path, data) -> {
                String service = path.substring(SERVICES.length());
                if (BinaryNames.isValid(service)) {
                    for (DescriptorParser.Line line : DescriptorParser.parse(data).providers()) {
                        dependencyDescriptors.computeIfAbsent(service, k -> new TreeSet<>()).add(line.provider());
                    }
                }
            });
        }

        List<Report.ArtifactSummary> summaries = new ArrayList<>();
        Map<String, Map<String, Set<String>>> declaredByArtifact = new TreeMap<>();
        for (Loaded a : analyzed) {
            Map<String, ClassModel> external = new HashMap<>();
            for (Loaded other : analyzed) {
                if (other != a) {
                    ClassIndex.putAll(external, other.models);
                }
            }
            ClassIndex.putAll(external, dependencyClasses);
            ArtifactCheck check = new ArtifactCheck(a, new ClassIndex(a.models, external), findings, dependencyDescriptors);
            check.run();
            declaredByArtifact.put(a.content.name(), check.declared);
            int pairs = check.declared.values().stream().mapToInt(Set::size).sum();
            summaries.add(new Report.ArtifactSummary(a.content.name(), check.moduleName, check.declared.size(), pairs));
        }
        applyPolicy(declaredByArtifact, findings);
        return new Report(summaries, findings, policy.failOn());
    }

    private Map<String, ClassModel> models(ArchiveContent content, List<Finding> findings, boolean report) {
        Map<String, ClassModel> models = new HashMap<>();
        for (Map.Entry<String, byte[]> e : content.classes().entrySet()) {
            try {
                ClassModel m = Bytecode.readClass(e.getValue());
                String expected = e.getKey().substring(0, e.getKey().length() - ".class".length()).replace('/', '.');
                if (m.name().equals(expected)) {
                    models.put(m.name(), m);
                } else if (report) {
                    findings.add(new Finding(Rule.SLC005, Severity.ERROR, content.name(), e.getKey(),
                            "class file declares " + m.name() + ", which does not match its path; it cannot be loaded"));
                }
            } catch (IllegalArgumentException ex) {
                if (report) {
                    findings.add(new Finding(Rule.SLC005, Severity.ERROR, content.name(), e.getKey(), ex.getMessage()));
                }
            }
        }
        return models;
    }

    private void applyPolicy(Map<String, Map<String, Set<String>>> declaredByArtifact, List<Finding> findings) {
        Map<String, Set<String>> all = new TreeMap<>();
        Map<String, Set<String>> artifactsByPair = new TreeMap<>();
        declaredByArtifact.forEach((artifact, declared) -> declared.forEach((service, providers) -> {
            all.computeIfAbsent(service, k -> new TreeSet<>()).addAll(providers);
            for (String p : providers) {
                artifactsByPair.computeIfAbsent(service + "=" + p, k -> new TreeSet<>()).add(artifact);
            }
        }));
        String scope = declaredByArtifact.size() == 1 ? declaredByArtifact.keySet().iterator().next() : "(all artifacts)";
        for (String service : policy.serviceTypes()) {
            if (!all.containsKey(service)) {
                findings.add(new Finding(Rule.SLC503, Severity.ERROR, scope, service,
                        "no analyzed artifact declares a provider for expected service " + service));
            }
        }
        for (String pair : policy.requiredProviders()) {
            String service = pair.substring(0, pair.indexOf('=')).trim();
            String provider = pair.substring(pair.indexOf('=') + 1).trim();
            if (!all.getOrDefault(service, Set.of()).contains(provider)) {
                findings.add(new Finding(Rule.SLC500, Severity.ERROR, scope, service + "=" + provider,
                        "required provider " + provider + " is not declared for " + service));
            }
        }
        artifactsByPair.forEach((pair, artifacts) -> {
            String service = pair.substring(0, pair.indexOf('='));
            String provider = pair.substring(pair.indexOf('=') + 1);
            for (String artifact : artifacts) {
                for (String forbidden : policy.forbiddenProviders()) {
                    boolean match = forbidden.contains("=")
                            ? forbidden.replace(" ", "").equals(pair)
                            : forbidden.equals(provider);
                    if (match) {
                        findings.add(new Finding(Rule.SLC501, Severity.ERROR, artifact, pair,
                                "provider " + provider + " is forbidden by policy (" + forbidden + ")"));
                    }
                }
                if (!policy.allowedProviderPackages().isEmpty()
                        && policy.allowedProviderPackages().stream().noneMatch(pkg -> BinaryNames.inPackage(provider, pkg))) {
                    findings.add(new Finding(Rule.SLC502, Severity.ERROR, artifact, pair,
                            "provider " + provider + " is outside allowedProviderPackages " + policy.allowedProviderPackages()));
                }
            }
            if (artifacts.size() > 1 && policy.duplicatePolicy() != DuplicatePolicy.ALLOW) {
                findings.add(new Finding(Rule.SLC400, duplicateSeverity(), String.join(", ", artifacts), pair,
                        "provider " + provider + " for " + service + " is declared by " + artifacts.size() + " artifacts"));
            }
        });
    }

    private Severity duplicateSeverity() {
        return policy.duplicatePolicy() == DuplicatePolicy.FAIL ? Severity.ERROR : Severity.WARNING;
    }

    private record Loaded(ArchiveContent content, Map<String, ClassModel> models) {
    }

    private final class ArtifactCheck {
        final Loaded artifact;
        final ClassIndex index;
        final List<Finding> findings;
        final Map<String, Set<String>> dependencyDescriptors;
        final Map<String, Set<String>> declared = new TreeMap<>();
        final Map<String, Set<String>> classpathDeclared = new TreeMap<>();
        final Set<String> reportedMissingServices = new TreeSet<>();
        final Set<String> reportedUnresolved = new TreeSet<>();
        String moduleName;

        ArtifactCheck(Loaded artifact, ClassIndex index, List<Finding> findings, Map<String, Set<String>> dependencyDescriptors) {
            this.artifact = artifact;
            this.index = index;
            this.findings = findings;
            this.dependencyDescriptors = dependencyDescriptors;
        }

        private String name() {
            return artifact.content.name();
        }

        private void add(Rule rule, String location, String message) {
            findings.add(new Finding(rule, rule.defaultSeverity(), name(), location, message));
        }

        void run() {
            checkDescriptors();
            ModuleModel module = readModule();
            if (module != null) {
                checkModule(module);
            }
            checkBundledProviders(module);
        }

        private void checkDescriptors() {
            for (Map.Entry<String, byte[]> e : artifact.content.descriptors().entrySet()) {
                String path = e.getKey();
                String service = path.substring(SERVICES.length());
                if (service.isEmpty() || service.endsWith("/")) {
                    continue;
                }
                if (service.indexOf('/') >= 0) {
                    add(Rule.SLC105, path, "ServiceLoader only reads files directly in META-INF/services/; this file is ignored");
                    continue;
                }
                if (!BinaryNames.isValid(service)) {
                    add(Rule.SLC101, path, "file name '" + service + "' is not a valid service binary name");
                    continue;
                }
                DescriptorParser.Result parsed = DescriptorParser.parse(e.getValue());
                if (parsed.utf8Error() != null) {
                    add(Rule.SLC100, path, parsed.utf8Error() + "; ServiceLoader will fail with ServiceConfigurationError");
                    continue;
                }
                for (DescriptorParser.Line bad : parsed.invalid()) {
                    add(Rule.SLC102, path + ":" + bad.number(), "'" + abbreviate(bad.provider()) + "' is not a valid provider binary name");
                }
                if (parsed.providers().isEmpty() && parsed.invalid().isEmpty()) {
                    add(Rule.SLC104, path, "descriptor declares no providers");
                }
                Set<String> seen = new LinkedHashSet<>();
                for (DescriptorParser.Line line : parsed.providers()) {
                    if (!seen.add(line.provider())) {
                        if (policy.duplicatePolicy() != DuplicatePolicy.ALLOW) {
                            findings.add(new Finding(Rule.SLC103, duplicateSeverity(), name(), path + ":" + line.number(),
                                    "provider " + line.provider() + " is listed more than once"));
                        }
                        continue;
                    }
                    declared.computeIfAbsent(service, k -> new TreeSet<>()).add(line.provider());
                    classpathDeclared.computeIfAbsent(service, k -> new TreeSet<>()).add(line.provider());
                    checkService(service, path);
                    checkClasspathProvider(service, line.provider(), path + ":" + line.number());
                }
            }
        }

        private boolean checkService(String service, String location) {
            if (index.find(service).isPresent()) {
                return true;
            }
            if (reportedMissingServices.add(service)) {
                add(Rule.SLC200, location, "service type " + service + " is not in the artifact, its dependencies or the JDK");
            }
            return false;
        }

        private void checkClasspathProvider(String service, String provider, String location) {
            Optional<ClassModel> found = index.find(provider);
            if (found.isEmpty()) {
                add(Rule.SLC201, location, "provider class " + provider + " is not in the artifact or its dependencies");
                return;
            }
            ClassModel m = found.get();
            if (!m.isPublic()) {
                add(Rule.SLC202, location, "provider " + provider + " is not public");
            }
            if (!checkInstantiable(m, location)) {
                return;
            }
            if (!m.publicNoArgConstructor()) {
                add(Rule.SLC205, location, "provider " + provider + " has no public no-argument constructor");
            }
            checkAssignable(provider, service, location, Rule.SLC204, "provider " + provider);
        }

        private boolean checkInstantiable(ClassModel m, String location) {
            String why = null;
            if (m.isInterface()) {
                why = "is an interface";
            } else if (m.isAbstract()) {
                why = "is abstract";
            } else if (m.isEnum()) {
                why = "is an enum";
            } else if (!m.isTopLevelOrStaticNested()) {
                why = "is an inner (non-static), local or anonymous class";
            }
            if (why != null) {
                add(Rule.SLC203, location, "provider " + m.name() + " " + why + " and cannot be instantiated by ServiceLoader");
                return false;
            }
            return true;
        }

        private void checkAssignable(String type, String service, String location, Rule rule, String subject) {
            switch (index.isAssignable(type, service)) {
                case NO -> add(rule, location, subject + " is not a subtype of " + service);
                case UNKNOWN -> {
                    String missing = index.firstUnresolved(type).orElse(type);
                    if (reportedUnresolved.add(type + "->" + service)) {
                        add(Rule.SLC206, location, "cannot prove " + type + " is a subtype of " + service
                                + " because " + missing + " is not available; add the dependency that contains it");
                    }
                }
                case YES -> {
                }
            }
        }

        private ModuleModel readModule() {
            byte[] data = artifact.content.moduleInfo();
            if (data == null) {
                return null;
            }
            try {
                ModuleModel module = Bytecode.readModule(data);
                moduleName = module.name();
                return module;
            } catch (IllegalArgumentException e) {
                add(Rule.SLC005, artifact.content.moduleInfoPath(), e.getMessage());
                return null;
            }
        }

        private void checkModule(ModuleModel module) {
            String where = artifact.content.moduleInfoPath();
            for (String used : new TreeSet<>(module.uses())) {
                if (index.find(used).isEmpty()) {
                    add(Rule.SLC302, where + " uses " + used, "used service type " + used + " is not in the module, its dependencies or the JDK");
                }
            }
            for (Map.Entry<String, List<String>> e : new TreeMap<>(module.provides()).entrySet()) {
                String service = e.getKey();
                String location = where + " provides " + service;
                boolean serviceFound = checkService(service, location);
                for (String provider : e.getValue()) {
                    declared.computeIfAbsent(service, k -> new TreeSet<>()).add(provider);
                    checkModuleProvider(service, provider, location + " with " + provider, serviceFound);
                }
                Set<String> cp = classpathDeclared.get(service);
                if (cp != null) {
                    for (String provider : e.getValue()) {
                        if (!cp.contains(provider)) {
                            add(Rule.SLC310, location, "module provides " + provider + " but META-INF/services/" + service
                                    + " does not list it, so class-path users will not find it");
                        }
                    }
                    for (String provider : cp) {
                        if (!e.getValue().contains(provider)) {
                            add(Rule.SLC311, SERVICES + service, "provider " + provider
                                    + " is only in META-INF/services; when loaded as module " + module.name() + " it is ignored");
                        }
                    }
                }
            }
            for (String service : classpathDeclared.keySet()) {
                if (!module.provides().containsKey(service)) {
                    add(Rule.SLC311, SERVICES + service, "module " + module.name() + " has no 'provides " + service
                            + "'; when loaded as a named module this descriptor is ignored");
                }
            }
        }

        private void checkModuleProvider(String service, String provider, String location, boolean serviceFound) {
            if (!index.isLocal(provider)) {
                add(Rule.SLC300, location, "provider " + provider + " is not a class of this module");
                return;
            }
            ClassModel m = index.find(provider).orElseThrow();
            if (!m.isPublic()) {
                add(Rule.SLC202, location, "provider " + provider + " is not public");
            }
            if (!m.isTopLevelOrStaticNested()) {
                add(Rule.SLC203, location, "provider " + provider + " is an inner (non-static), local or anonymous class");
                return;
            }
            if (m.providerMethodReturn() != null) {
                if (m.providerMethodReturn().isEmpty()) {
                    add(Rule.SLC301, location, provider + ".provider() must return a reference type assignable to " + service);
                } else if (serviceFound) {
                    checkAssignable(m.providerMethodReturn(), service, location, Rule.SLC301,
                            provider + ".provider() return type " + m.providerMethodReturn());
                }
                return;
            }
            if (!checkInstantiable(m, location)) {
                return;
            }
            if (!m.publicNoArgConstructor()) {
                add(Rule.SLC205, location, "provider " + provider + " has neither a public static provider() method nor a public no-argument constructor");
            }
            if (serviceFound) {
                checkAssignable(provider, service, location, Rule.SLC204, "provider " + provider);
            }
        }

        private void checkBundledProviders(ModuleModel module) {
            dependencyDescriptors.forEach((service, providers) -> {
                for (String provider : providers) {
                    if (!index.isLocal(provider)) {
                        continue;
                    }
                    boolean registered = classpathDeclared.getOrDefault(service, Set.of()).contains(provider)
                            || module != null && module.provides().getOrDefault(service, List.of()).contains(provider);
                    if (!registered) {
                        add(Rule.SLC401, SERVICES + service, "provider " + provider + " is bundled and a dependency registers it for "
                                + service + ", but this artifact does not; descriptors were probably overwritten while shading"
                                + " (use the shade plugin's ServicesResourceTransformer)");
                    }
                }
            });
        }
    }

    private static String abbreviate(String s) {
        String clean = s.codePoints().limit(200).collect(StringBuilder::new,
                (sb, cp) -> {
                    if (Character.isISOControl(cp) || Character.getType(cp) == Character.FORMAT) {
                        sb.append(String.format("\\u%04x", cp));
                    } else {
                        sb.appendCodePoint(cp);
                    }
                }, StringBuilder::append).toString();
        return s.codePointCount(0, s.length()) > 200 ? clean + "..." : clean;
    }
}
