package io.github.winplaybox.serviceloader;

import static io.github.winplaybox.serviceloader.Fixtures.classPath;
import static io.github.winplaybox.serviceloader.Fixtures.cls;
import static io.github.winplaybox.serviceloader.Fixtures.iface;
import static io.github.winplaybox.serviceloader.Fixtures.text;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.objectweb.asm.Opcodes;

class AnalyzerTest {
    static final String SPI = "com.acme.spi.Codec";
    static final String SVC = "META-INF/services/" + SPI;

    @TempDir
    Path tmp;

    Map<String, byte[]> base() {
        Map<String, byte[]> e = Fixtures.entries();
        e.put(classPath(SPI), iface(SPI));
        return e;
    }

    Report run(Map<String, byte[]> entries) throws IOException {
        return run(Policy.DEFAULT, entries);
    }

    Report run(Policy policy, Map<String, byte[]> entries) throws IOException {
        Path jar = Fixtures.jar(tmp.resolve("app-" + System.nanoTime() + ".jar"), entries);
        return new Analyzer(policy, Limits.DEFAULT).analyze(List.of(new Input("app.jar", jar)), List.of());
    }

    static Set<String> rules(Report r) {
        return r.findings().stream().map(f -> f.rule().name()).collect(Collectors.toCollection(TreeSet::new));
    }

    @Test
    void validClassPathProviderPasses() throws IOException {
        Map<String, byte[]> e = base();
        e.put(classPath("com.acme.impl.Gzip"), cls("com.acme.impl.Gzip").implementing(SPI).bytes());
        e.put(SVC, text("# codecs\ncom.acme.impl.Gzip\n"));
        Report r = run(e);
        assertEquals(Set.of(), rules(r), r.toText());
        assertEquals(0, r.exitCode());
        assertEquals("pass", r.status());
        assertEquals(1, r.artifacts().get(0).providerDeclarations());
    }

    @Test
    void neverInitializesProviderClasses() throws IOException {
        System.clearProperty(Fixtures.MARKER);
        validClassPathProviderPasses();
        assertNull(System.getProperty(Fixtures.MARKER));
    }

    @Test
    void indirectSubtypeAndJdkServicesResolve() throws IOException {
        Map<String, byte[]> e = Fixtures.entries();
        e.put(classPath("com.acme.Base"), cls("com.acme.Base").implementing("java.lang.Runnable").access(Opcodes.ACC_PUBLIC | Opcodes.ACC_ABSTRACT).bytes());
        e.put(classPath("com.acme.Impl"), cls("com.acme.Impl").extending("com.acme.Base").bytes());
        e.put("META-INF/services/java.lang.Runnable", text("com.acme.Impl\n"));
        Report r = run(e);
        assertEquals(Set.of(), rules(r), r.toText());
    }

    @Test
    void missingServiceAndProvider() throws IOException {
        Map<String, byte[]> e = Fixtures.entries();
        e.put(SVC, text("com.acme.Missing\n"));
        Report r = run(e);
        assertEquals(Set.of("SLC200", "SLC201"), rules(r));
        assertEquals(1, r.exitCode());
    }

    @Test
    void malformedDescriptors() throws IOException {
        Map<String, byte[]> e = base();
        e.put(classPath("com.acme.A"), cls("com.acme.A").implementing(SPI).bytes());
        e.put(SVC, text("com.acme.A\ncom.acme.A\nnot a name\n"));
        e.put("META-INF/services/1bad", text("com.acme.A\n"));
        e.put("META-INF/services/com.acme.Empty", text("# nothing\n"));
        e.put("META-INF/services/sub/com.acme.X", text("com.acme.A\n"));
        e.put("META-INF/services/com.acme.Utf", new byte[] {(byte) 0xFF});
        Report r = run(e);
        assertEquals(Set.of("SLC100", "SLC101", "SLC102", "SLC103", "SLC104", "SLC105"), rules(r), r.toText());
        Finding dup = r.findings().stream().filter(f -> f.rule() == Rule.SLC103).findFirst().orElseThrow();
        assertEquals(SVC + ":2", dup.location());
        assertEquals(Severity.WARNING, dup.severity());
    }

    @Test
    void providerContractViolations() throws IOException {
        Map<String, byte[]> e = base();
        e.put(classPath("com.acme.Hidden"), cls("com.acme.Hidden").implementing(SPI).access(Opcodes.ACC_SUPER).bytes());
        e.put(classPath("com.acme.Abs"), cls("com.acme.Abs").implementing(SPI).access(Opcodes.ACC_PUBLIC | Opcodes.ACC_ABSTRACT).bytes());
        e.put(classPath("com.acme.Other"), cls("com.acme.Other").implementing("java.lang.Runnable").bytes());
        e.put(classPath("com.acme.NoCtor"), cls("com.acme.NoCtor").implementing(SPI).ctor(Opcodes.ACC_PRIVATE).bytes());
        e.put(classPath("com.acme.Outer$Inner"), cls("com.acme.Outer$Inner").implementing(SPI).nestedIn("com.acme.Outer", Opcodes.ACC_PUBLIC).bytes());
        e.put(classPath("com.acme.Outer$Static"), cls("com.acme.Outer$Static").implementing(SPI).nestedIn("com.acme.Outer", Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC).bytes());
        e.put(classPath("com.acme.Outer$Priv"), cls("com.acme.Outer$Priv").implementing(SPI).nestedIn("com.acme.Outer", Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC).bytes());
        e.put(SVC, text(String.join("\n", "com.acme.Hidden", "com.acme.Abs", "com.acme.Other", "com.acme.NoCtor",
                "com.acme.Outer$Inner", "com.acme.Outer$Static", "com.acme.Outer$Priv")));
        Report r = run(e);
        Map<String, Set<String>> byLine = r.findings().stream().collect(Collectors.groupingBy(Finding::location,
                Collectors.mapping(f -> f.rule().name(), Collectors.toCollection(TreeSet::new))));
        assertEquals(Set.of("SLC202"), byLine.get(SVC + ":1"));
        assertEquals(Set.of("SLC203"), byLine.get(SVC + ":2"));
        assertEquals(Set.of("SLC204"), byLine.get(SVC + ":3"));
        assertEquals(Set.of("SLC205"), byLine.get(SVC + ":4"));
        assertEquals(Set.of("SLC203"), byLine.get(SVC + ":5"));
        assertNull(byLine.get(SVC + ":6"));
        assertEquals(Set.of("SLC202"), byLine.get(SVC + ":7"));
    }

    @Test
    void unresolvedHierarchyIsIncompleteNotPass() throws IOException {
        Map<String, byte[]> e = base();
        e.put(classPath("com.acme.Impl"), cls("com.acme.Impl").extending("org.dep.Missing").bytes());
        e.put(SVC, text("com.acme.Impl\n"));
        Report r = run(e);
        assertEquals(Set.of("SLC206"), rules(r));
        assertFalse(r.complete());
        assertEquals(2, r.exitCode());
        assertEquals("incomplete", r.status());
    }

    @Test
    void dependencyOnClasspathResolvesHierarchy() throws IOException {
        Map<String, byte[]> dep = Fixtures.entries();
        dep.put(classPath("org.dep.Base"), cls("org.dep.Base").implementing(SPI).bytes());
        dep.put(classPath(SPI), iface(SPI));
        Path depJar = Fixtures.jar(tmp.resolve("dep.jar"), dep);
        Map<String, byte[]> e = Fixtures.entries();
        e.put(classPath("com.acme.Impl"), cls("com.acme.Impl").extending("org.dep.Base").bytes());
        e.put(SVC, text("com.acme.Impl\n"));
        Path jar = Fixtures.jar(tmp.resolve("app.jar"), e);
        Report r = new Analyzer(Policy.DEFAULT, Limits.DEFAULT).analyze(List.of(Input.of(jar)), List.of(Input.of(depJar)));
        assertEquals(Set.of(), rules(r), r.toText());
    }

    @Test
    void jpmsValidWithProviderMethodAndConstructor() throws IOException {
        Map<String, byte[]> e = base();
        e.put(classPath("com.acme.Factory"), cls("com.acme.Factory").ctor(null).providerMethod("com.acme.Impl").bytes());
        e.put(classPath("com.acme.Impl"), cls("com.acme.Impl").implementing(SPI).bytes());
        e.put("module-info.class", Fixtures.module("com.acme", List.of(SPI, "java.lang.Runnable"), Map.of(SPI, List.of("com.acme.Factory", "com.acme.Impl"))));
        Report r = run(e);
        assertEquals(Set.of(), rules(r), r.toText());
        assertEquals("com.acme", r.artifacts().get(0).module());
    }

    @Test
    void jpmsViolations() throws IOException {
        Map<String, byte[]> e = base();
        e.put(classPath("com.acme.BadFactory"), cls("com.acme.BadFactory").providerMethod("java.lang.String").bytes());
        e.put(classPath("com.acme.IntFactory"), cls("com.acme.IntFactory").providerMethod("int").bytes());
        e.put(classPath("com.acme.NoCtor"), cls("com.acme.NoCtor").implementing(SPI).ctor(null).bytes());
        e.put("module-info.class", Fixtures.module("com.acme", List.of("com.acme.Unknown"),
                Map.of(SPI, List.of("com.acme.BadFactory", "com.acme.IntFactory", "com.acme.NoCtor", "org.elsewhere.Impl"))));
        Report r = run(e);
        assertEquals(Set.of("SLC205", "SLC300", "SLC301", "SLC302"), rules(r), r.toText());
        assertEquals(2, r.findings().stream().filter(f -> f.rule() == Rule.SLC301).count());
    }

    @Test
    void multiReleaseModuleDescriptorAndClassPathConsistency() throws IOException {
        Map<String, byte[]> e = base();
        e.put(classPath("com.acme.A"), cls("com.acme.A").implementing(SPI).bytes());
        e.put(classPath("com.acme.B"), cls("com.acme.B").implementing(SPI).bytes());
        e.put(SVC, text("com.acme.A\n"));
        e.put("META-INF/services/java.lang.Runnable", text("com.acme.R\n"));
        e.put(classPath("com.acme.R"), cls("com.acme.R").implementing("java.lang.Runnable").bytes());
        e.put("META-INF/versions/9/module-info.class", Fixtures.module("com.acme", List.of(), Map.of(SPI, List.of("com.acme.B"))));
        Report r = run(e);
        assertEquals(Set.of("SLC310", "SLC311"), rules(r), r.toText());
        assertEquals(0, r.exitCode());
    }

    @Test
    void shadedJarThatLostADescriptorIsReported() throws IOException {
        Map<String, byte[]> a = Fixtures.entries();
        a.put(classPath("org.a.ImplA"), cls("org.a.ImplA").implementing(SPI).bytes());
        a.put(SVC, text("org.a.ImplA\n"));
        Map<String, byte[]> b = Fixtures.entries();
        b.put(classPath("org.b.ImplB"), cls("org.b.ImplB").implementing(SPI).bytes());
        b.put(SVC, text("org.b.ImplB\n"));
        Map<String, byte[]> shaded = base();
        shaded.putAll(a);
        shaded.put(classPath("org.b.ImplB"), b.get(classPath("org.b.ImplB")));
        Path jarA = Fixtures.jar(tmp.resolve("a.jar"), a);
        Path jarB = Fixtures.jar(tmp.resolve("b.jar"), b);
        Path out = Fixtures.jar(tmp.resolve("shaded.jar"), shaded);
        Report r = new Analyzer(Policy.DEFAULT, Limits.DEFAULT).analyze(List.of(Input.of(out)), List.of(Input.of(jarA), Input.of(jarB)));
        assertEquals(Set.of("SLC401"), rules(r), r.toText());
        assertTrue(r.findings().get(0).message().contains("org.b.ImplB"));
    }

    @Test
    void policyRules() throws IOException {
        Map<String, byte[]> e = base();
        e.put(classPath("com.acme.impl.A"), cls("com.acme.impl.A").implementing(SPI).bytes());
        e.put(classPath("org.thirdparty.B"), cls("org.thirdparty.B").implementing(SPI).bytes());
        e.put(SVC, text("com.acme.impl.A\norg.thirdparty.B\n"));
        Policy policy = new Policy(List.of(SPI, "com.acme.spi.Other"), List.of(SPI + "=com.acme.impl.Z"),
                List.of("org.thirdparty.B"), List.of("com.acme"), DuplicatePolicy.WARN, Severity.ERROR);
        Report r = run(policy, e);
        assertEquals(Set.of("SLC500", "SLC501", "SLC502", "SLC503"), rules(r), r.toText());
    }

    @Test
    void duplicatesAcrossArtifactsFollowPolicy() throws IOException {
        Map<String, byte[]> e = base();
        e.put(classPath("com.acme.A"), cls("com.acme.A").implementing(SPI).bytes());
        e.put(SVC, text("com.acme.A\n"));
        Path one = Fixtures.jar(tmp.resolve("one.jar"), e);
        Path two = Fixtures.jar(tmp.resolve("two.jar"), e);
        List<Input> inputs = List.of(Input.of(one), Input.of(two));
        Report warn = new Analyzer(Policy.DEFAULT, Limits.DEFAULT).analyze(inputs, List.of());
        assertEquals(Set.of("SLC400"), rules(warn));
        assertEquals(0, warn.exitCode());
        Policy fail = new Policy(List.of(), List.of(), List.of(), List.of(), DuplicatePolicy.FAIL, Severity.ERROR);
        assertEquals(1, new Analyzer(fail, Limits.DEFAULT).analyze(inputs, List.of()).exitCode());
        Policy allow = new Policy(List.of(), List.of(), List.of(), List.of(), DuplicatePolicy.ALLOW, Severity.ERROR);
        assertEquals(Set.of(), rules(new Analyzer(allow, Limits.DEFAULT).analyze(inputs, List.of())));
        Policy strict = new Policy(List.of(), List.of(), List.of(), List.of(), DuplicatePolicy.WARN, Severity.WARNING);
        assertEquals(1, new Analyzer(strict, Limits.DEFAULT).analyze(inputs, List.of()).exitCode());
    }

    @Test
    void classDirectoryInput() throws IOException {
        Path dir = tmp.resolve("classes");
        Map<String, byte[]> e = base();
        e.put(classPath("com.acme.A"), cls("com.acme.A").implementing(SPI).bytes());
        e.put(SVC, text("com.acme.A\n"));
        for (Map.Entry<String, byte[]> entry : e.entrySet()) {
            Path p = dir.resolve(entry.getKey());
            Files.createDirectories(p.getParent());
            Files.write(p, entry.getValue());
        }
        Report r = new Analyzer(Policy.DEFAULT, Limits.DEFAULT).analyze(List.of(new Input("target/classes", dir)), List.of());
        assertEquals(Set.of(), rules(r), r.toText());
        assertEquals(1, r.artifacts().get(0).providerDeclarations());
    }

    @Test
    void reportsAreDeterministicAndOrderIndependent() throws IOException {
        Map<String, byte[]> e = Fixtures.entries();
        e.put(SVC, text("com.acme.Z\ncom.acme.A\n"));
        Path one = Fixtures.jar(tmp.resolve("one.jar"), e);
        Path two = Fixtures.jar(tmp.resolve("two.jar"), e);
        Analyzer analyzer = new Analyzer(Policy.DEFAULT, Limits.DEFAULT);
        Report a = analyzer.analyze(List.of(Input.of(one), Input.of(two)), List.of());
        Report b = analyzer.analyze(List.of(Input.of(two), Input.of(one)), List.of());
        assertEquals(a.toJson(), b.toJson());
        assertEquals(a.toText(), b.toText());
        assertFalse(a.toJson().contains(tmp.toString()), "reports must not contain absolute paths");
        assertTrue(a.toJson().startsWith("{\n  \"schemaVersion\": 1,\n  \"status\": \"fail\",\n  \"exitCode\": 1,"));
    }
}
