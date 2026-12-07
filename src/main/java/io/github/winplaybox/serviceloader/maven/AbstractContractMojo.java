package io.github.winplaybox.serviceloader.maven;

import io.github.winplaybox.serviceloader.Analyzer;
import io.github.winplaybox.serviceloader.DuplicatePolicy;
import io.github.winplaybox.serviceloader.Input;
import io.github.winplaybox.serviceloader.Limits;
import io.github.winplaybox.serviceloader.Policy;
import io.github.winplaybox.serviceloader.Report;
import io.github.winplaybox.serviceloader.Severity;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.apache.maven.artifact.Artifact;
import org.apache.maven.execution.MavenSession;
import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugins.annotations.Parameter;
import org.apache.maven.project.MavenProject;

/** Shared configuration and execution for the {@code check} and {@code report} goals. */
abstract class AbstractContractMojo extends AbstractMojo {
    private static final Set<String> MAIN_SCOPES = Set.of(Artifact.SCOPE_COMPILE, Artifact.SCOPE_RUNTIME, Artifact.SCOPE_PROVIDED, Artifact.SCOPE_SYSTEM);

    @Parameter(defaultValue = "${project}", readonly = true, required = true)
    MavenProject project;

    @Parameter(defaultValue = "${session}", readonly = true, required = true)
    MavenSession session;

    /** JARs or class directories to analyze. Defaults to the project's main artifact, or {@code target/classes}. */
    @Parameter
    List<File> artifacts;

    /** Services that at least one analyzed artifact must declare. */
    @Parameter(property = "slc.serviceTypes")
    List<String> serviceTypes;

    /** {@code service=provider} pairs that must be declared. */
    @Parameter
    List<String> requiredProviders;

    /** {@code provider} or {@code service=provider} entries that must not be declared. */
    @Parameter
    List<String> forbiddenProviders;

    /** If set, every provider must be in one of these packages or a sub-package. */
    @Parameter
    List<String> allowedProviderPackages;

    /** {@code allow}, {@code warn} or {@code fail}. */
    @Parameter(property = "slc.duplicatePolicy", defaultValue = "warn")
    String duplicatePolicy;

    /** {@code error} or {@code warning}: minimum severity that fails {@code check}. */
    @Parameter(property = "slc.failOn", defaultValue = "error")
    String failOn;

    /** Also analyze the test classes (or attached test JAR) and resolve test-scoped dependencies. */
    @Parameter(property = "slc.includeTestArtifacts", defaultValue = "false")
    boolean includeTestArtifacts;

    /** Also analyze the main artifacts of every reactor project built before this one. */
    @Parameter(property = "slc.scanReactorArtifacts", defaultValue = "false")
    boolean scanReactorArtifacts;

    /** Maximum entries per archive. */
    @Parameter(property = "slc.maxArchiveEntries", defaultValue = "100000")
    int maxArchiveEntries;

    /** Maximum uncompressed bytes of one entry that is read. */
    @Parameter(property = "slc.maxEntryBytes", defaultValue = "16777216")
    long maxEntryBytes;

    /** Maximum uncompressed bytes read from one archive. */
    @Parameter(property = "slc.maxTotalBytes", defaultValue = "536870912")
    long maxTotalBytes;

    /** Where {@code report.json} and {@code report.txt} are written. */
    @Parameter(property = "slc.outputDirectory", defaultValue = "${project.build.directory}/service-loader-contract")
    File outputDirectory;

    /** Skip the goal. */
    @Parameter(property = "slc.skip", defaultValue = "false")
    boolean skip;

    /** Runs the analysis and writes the reports; returns {@code null} when there is nothing to analyze. */
    Report analyzeAndWrite() throws MojoExecutionException {
        Policy policy;
        Limits limits;
        try {
            policy = new Policy(serviceTypes, requiredProviders, forbiddenProviders, allowedProviderPackages,
                    DuplicatePolicy.parse(duplicatePolicy), Severity.parse(failOn));
            limits = new Limits(maxArchiveEntries, maxEntryBytes, maxTotalBytes);
        } catch (IllegalArgumentException e) {
            throw new MojoExecutionException("Invalid service-loader-contract configuration: " + e.getMessage(), e);
        }
        List<Input> inputs = inputs();
        if (inputs.isEmpty()) {
            getLog().info("service-loader-contract: nothing to analyze (no artifact file or classes directory)");
            return null;
        }
        Report report = new Analyzer(policy, limits).analyze(inputs, classpath(inputs));
        Path dir = outputDirectory.toPath();
        try {
            Files.createDirectories(dir);
            Files.writeString(dir.resolve("report.json"), report.toJson(), StandardCharsets.UTF_8);
            Files.writeString(dir.resolve("report.txt"), report.toText(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new MojoExecutionException("Cannot write service-loader-contract report to " + dir, e);
        }
        for (String line : report.toText().split("\n")) {
            if (line.startsWith("ERROR ")) {
                getLog().error(line);
            } else if (line.startsWith("WARNING ")) {
                getLog().warn(line);
            } else {
                getLog().info(line);
            }
        }
        return report;
    }

    private List<Input> inputs() {
        Map<Path, Input> inputs = new LinkedHashMap<>();
        Path base = project.getBasedir().toPath();
        if (artifacts != null && !artifacts.isEmpty()) {
            for (File f : artifacts) {
                add(inputs, f, display(base, f.toPath()));
            }
        } else {
            addProject(inputs, project, base);
            if (includeTestArtifacts) {
                addTests(inputs, project, base);
            }
        }
        if (scanReactorArtifacts && session != null) {
            for (MavenProject p : session.getProjects()) {
                if (p != project) {
                    addProject(inputs, p, base);
                    if (includeTestArtifacts) {
                        addTests(inputs, p, base);
                    }
                }
            }
        }
        return new ArrayList<>(inputs.values());
    }

    private void addProject(Map<Path, Input> inputs, MavenProject p, Path base) {
        File file = p.getArtifact() == null ? null : p.getArtifact().getFile();
        if (file != null && file.isFile()) {
            add(inputs, file, p.getArtifactId() + ":" + file.getName());
            return;
        }
        if (p == project && !"pom".equals(p.getPackaging())) {
            File classes = new File(p.getBuild().getOutputDirectory());
            if (classes.isDirectory()) {
                add(inputs, classes, p.getArtifactId() + ":" + display(p.getBasedir().toPath(), classes.toPath()));
            }
        }
    }

    private void addTests(Map<Path, Input> inputs, MavenProject p, Path base) {
        for (Artifact attached : p.getAttachedArtifacts()) {
            if ("tests".equals(attached.getClassifier()) && attached.getFile() != null && attached.getFile().isFile()) {
                add(inputs, attached.getFile(), p.getArtifactId() + ":" + attached.getFile().getName());
                return;
            }
        }
        File testClasses = new File(p.getBuild().getTestOutputDirectory());
        if (testClasses.isDirectory()) {
            add(inputs, testClasses, p.getArtifactId() + ":" + display(p.getBasedir().toPath(), testClasses.toPath()));
        }
    }

    private static void add(Map<Path, Input> inputs, File file, String name) {
        inputs.putIfAbsent(file.toPath().toAbsolutePath().normalize(), new Input(name, file.toPath()));
    }

    private List<Input> classpath(List<Input> analyzed) {
        Set<Path> skip = new java.util.HashSet<>();
        for (Input in : analyzed) {
            skip.add(in.path().toAbsolutePath().normalize());
        }
        List<Input> cp = new ArrayList<>();
        List<MavenProject> projects = new ArrayList<>();
        projects.add(project);
        if (scanReactorArtifacts && session != null) {
            projects.addAll(session.getProjects());
        }
        Set<Path> added = new java.util.HashSet<>();
        for (MavenProject p : projects) {
            for (Artifact a : p.getArtifacts()) {
                if (a.getFile() == null || !(includeTestArtifacts || MAIN_SCOPES.contains(a.getScope()))) {
                    continue;
                }
                Path path = a.getFile().toPath().toAbsolutePath().normalize();
                if (!skip.contains(path) && added.add(path)) {
                    cp.add(new Input(a.getGroupId() + ":" + a.getArtifactId() + ":" + a.getVersion(), a.getFile().toPath()));
                }
            }
            if (includeTestArtifacts && p == project) {
                Path classes = new File(p.getBuild().getOutputDirectory()).toPath().toAbsolutePath().normalize();
                if (Files.isDirectory(classes) && !skip.contains(classes) && added.add(classes)) {
                    cp.add(new Input(p.getArtifactId() + ":classes", classes));
                }
            }
        }
        return cp;
    }

    private static String display(Path base, Path path) {
        Path abs = path.toAbsolutePath().normalize();
        Path b = base.toAbsolutePath().normalize();
        String s = abs.startsWith(b) ? b.relativize(abs).toString() : String.valueOf(abs.getFileName());
        return s.replace('\\', '/');
    }
}
