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
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;

/**
 * Rewrites the pom's {@code magik-module} dependencies from module.def {@code requires},
 * keeping formatting and comments. Command-line only: {@code mvn magik:sync-dependencies}
 * (docs/decisions/0004).
 */
@Mojo(name = "sync-dependencies", threadSafe = true, requiresProject = true)
public class SyncDependenciesMojo extends AbstractDependencyMojo {

    @Parameter(property = "magik.dryRun", defaultValue = "false")
    private boolean dryRun;

    @Override
    public void execute() throws MojoExecutionException, MojoFailureException {
        Path pom = pomFile();
        List<Coordinate> wanted;
        try {
            wanted = wantedDependencies();
        } catch (UnmappedModuleException e) {
            throw new MojoFailureException(e.getMessage());
        }
        try {
            String original = Files.readString(pom, StandardCharsets.UTF_8);
            String updated = PomDependencyEditor.syncMagikDependencies(original, wanted);
            if (updated.equals(original)) {
                getLog().info("magik-module dependencies in " + pom.getFileName() + " already in sync");
                return;
            }
            List<Coordinate> actual = PomDependencyEditor.readMagikDependencies(original);
            for (String line : differenceLines(wanted, actual)) {
                getLog().info("  " + line);
            }
            if (dryRun) {
                getLog().info("dry run: " + pom.getFileName() + " not written");
                return;
            }
            // The editor keeps the file's line endings; the pom is UTF-8 (the XML declaration's default).
            Files.writeString(pom, updated, StandardCharsets.UTF_8);
            getLog().info("updated magik-module dependencies in " + pom.getFileName());
        } catch (IllegalArgumentException e) {
            throw new MojoExecutionException("cannot parse " + pom + ": " + e.getMessage(), e);
        } catch (IOException e) {
            throw new MojoExecutionException("cannot update " + pom, e);
        }
    }
}
