package com.keronic.majestik.maven.mojo;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import com.keronic.majestik.maven.deps.Coordinate;
import com.keronic.majestik.maven.deps.PomDependencyEditor;
import com.keronic.majestik.maven.deps.UnmappedModuleException;

import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugin.MojoFailureException;
import org.apache.maven.plugins.annotations.LifecyclePhase;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;

/**
 * Fails when the pom's {@code magik-module} dependencies disagree with module.def {@code requires}
 * (docs/decisions/0003, 0004).
 */
@Mojo(name = "check-dependencies", defaultPhase = LifecyclePhase.VALIDATE, threadSafe = true)
public class CheckDependenciesMojo extends AbstractDependencyMojo {

    @Parameter(property = "magik.skipDependencyCheck", defaultValue = "false")
    private boolean skip;

    @Override
    public void execute() throws MojoExecutionException, MojoFailureException {
        if (skip) {
            return;
        }
        Path pom = pomFile();
        List<Coordinate> wanted;
        try {
            wanted = wantedDependencies();
        } catch (UnmappedModuleException e) {
            throw new MojoFailureException(e.getMessage());
        }
        List<Coordinate> actual;
        try {
            String text = Files.readString(pom, StandardCharsets.UTF_8);
            actual = PomDependencyEditor.readMagikDependencies(text);
            if (PomDependencyEditor.inSync(text, wanted)) {
                getLog().debug("magik-module dependencies in " + pom.getFileName() + " are in sync with module.def");
                return;
            }
        } catch (IOException e) {
            throw new MojoExecutionException("cannot read " + pom, e);
        } catch (IllegalArgumentException e) {
            throw new MojoExecutionException("cannot parse " + pom + ": " + e.getMessage(), e);
        }
        throw new MojoFailureException("magik-module dependencies in " + pom.getFileName()
                + " are out of sync with module.def requires:\n"
                + describeDifference(wanted, actual)
                + "Run 'mvn magik:sync-dependencies' to update the pom.");
    }
}
