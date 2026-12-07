package io.github.winplaybox.serviceloader.maven;

import io.github.winplaybox.serviceloader.Report;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugin.MojoFailureException;
import org.apache.maven.plugins.annotations.LifecyclePhase;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;
import org.apache.maven.plugins.annotations.ResolutionScope;

/**
 * Validates ServiceLoader descriptors and JPMS {@code uses}/{@code provides} of the built artifact
 * and fails the build on violations or incomplete analysis.
 */
@Mojo(name = "check", defaultPhase = LifecyclePhase.VERIFY, requiresDependencyResolution = ResolutionScope.TEST, threadSafe = true)
public class CheckMojo extends AbstractContractMojo {

    /** Fail when the analysis is incomplete (unreadable input, exceeded limits, unresolved types). */
    @Parameter(property = "slc.failOnIncomplete", defaultValue = "true")
    boolean failOnIncomplete;

    @Override
    public void execute() throws MojoExecutionException, MojoFailureException {
        if (skip) {
            getLog().info("service-loader-contract: skipped");
            return;
        }
        Report report = analyzeAndWrite();
        if (report == null) {
            return;
        }
        if (report.exitCode() == Report.EXIT_VIOLATION) {
            throw new MojoFailureException("service-loader-contract: " + report.violations()
                    + " violation(s); see " + outputDirectory.toPath().resolve("report.txt"));
        }
        if (!report.complete() && failOnIncomplete) {
            throw new MojoFailureException("service-loader-contract: analysis incomplete, so the contract could not be verified; see "
                    + outputDirectory.toPath().resolve("report.txt") + " (set failOnIncomplete=false to allow)");
        }
    }
}
