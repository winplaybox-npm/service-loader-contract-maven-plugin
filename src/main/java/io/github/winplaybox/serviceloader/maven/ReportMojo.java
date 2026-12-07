package io.github.winplaybox.serviceloader.maven;

import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugins.annotations.LifecyclePhase;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.ResolutionScope;

/** Writes {@code report.json} and {@code report.txt} without failing the build on findings. */
@Mojo(name = "report", defaultPhase = LifecyclePhase.VERIFY, requiresDependencyResolution = ResolutionScope.TEST, threadSafe = true)
public class ReportMojo extends AbstractContractMojo {
    @Override
    public void execute() throws MojoExecutionException {
        if (skip) {
            getLog().info("service-loader-contract: skipped");
            return;
        }
        analyzeAndWrite();
    }
}
