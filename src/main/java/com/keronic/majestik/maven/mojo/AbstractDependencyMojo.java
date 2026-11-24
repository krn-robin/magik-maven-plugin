package com.keronic.majestik.maven.mojo;

import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import com.keronic.majestik.maven.deps.Coordinate;
import com.keronic.majestik.maven.deps.ModuleCoordinates;
import com.keronic.majestik.maven.deps.UnmappedModuleException;
import com.keronic.majestik.maven.PluginDefaults;
import com.keronic.majestik.maven.engine.EngineArtifacts;
import com.keronic.majestik.maven.engine.EngineModules;
import com.keronic.majestik.maven.engine.EngineResolutionException;
import com.keronic.majestik.maven.engine.EngineResolver;
import com.keronic.majestik.maven.engine.MunitRelease;
import com.keronic.majestik.maven.moduledef.ModuleDef;

import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugins.annotations.Component;
import org.apache.maven.plugins.annotations.Parameter;
import org.apache.maven.project.MavenProject;
import org.eclipse.aether.RepositorySystem;
import org.eclipse.aether.RepositorySystemSession;
import org.eclipse.aether.repository.RemoteRepository;

/**
 * Shared parameters and logic for the dependency goals ({@code check-dependencies}, {@code sync-dependencies}).
 * Both derive the wanted Magik dependencies from module.def {@code requires} (decision 0003).
 */
public abstract class AbstractDependencyMojo extends AbstractMojo {

    @Parameter(defaultValue = "${project}", readonly = true, required = true)
    protected MavenProject project;

    @Parameter(property = "magik.moduleDirectory", defaultValue = "${project.basedir}")
    protected File moduleDirectory;

    @Parameter(property = "magik.engineVersion", defaultValue = "${majestik.engine.version}")
    protected String engineVersion;

    @Parameter(property = "magik.workDirectory", defaultValue = "${project.build.directory}/magik")
    protected File workDirectory;

    /** Group for modules without an explicit mapping. */
    @Parameter(property = "magik.defaultGroupId", defaultValue = "${project.groupId}")
    protected String defaultGroupId;

    /** Version written for dependencies that have no explicit version. */
    @Parameter(property = "magik.dependencyVersion", defaultValue = "${project.version}")
    protected String dependencyVersion;

    /** When true, versions are omitted and come from dependencyManagement / a BOM. */
    @Parameter(property = "magik.managedVersions", defaultValue = "false")
    protected boolean managedVersions;

    /** Module name to {@code groupId:artifactId} or {@code groupId:artifactId:version}. */
    @Parameter
    protected Map<String, String> moduleMappings;

    /** Module names treated as engine-provided, e.g. modules supplied by another runtime jar. */
    @Parameter
    protected List<String> additionalProvidedModules;

    @Component
    protected RepositorySystem repositorySystem;

    @Parameter(defaultValue = "${repositorySystemSession}", readonly = true, required = true)
    protected RepositorySystemSession repositorySession;

    @Parameter(defaultValue = "${project.remoteProjectRepositories}", readonly = true)
    protected List<RemoteRepository> remoteRepositories;

    /** The pom that the goals read and (for sync) rewrite. */
    protected Path pomFile() throws MojoExecutionException {
        File file = project.getFile();
        if (file == null) {
            throw new MojoExecutionException("this goal needs a project with a pom.xml");
        }
        return file.toPath();
    }

    /**
     * The Magik dependencies that module.def {@code requires} calls for, in requires order.
     *
     * @throws UnmappedModuleException when a required module has no coordinate
     */
    protected List<Coordinate> wantedDependencies() throws MojoExecutionException, UnmappedModuleException {
        EngineArtifacts engine = resolveEngine();
        Set<String> provided;
        try {
            // A *_test project requires munit_base, which the engine release's munit jar provides (MunitRelease).
            List<String> munit = MunitRelease.TEST_PACKAGING.equals(project.getPackaging())
                    ? List.of(MunitRelease.PROVIDED_MODULE) : null;
            provided = union(union(EngineModules.providedModules(engine.majestikJar()), additionalProvidedModules),
                    munit);
        } catch (IOException e) {
            throw new MojoExecutionException("cannot read provided modules from " + engine.majestikJar(), e);
        }
        ModuleDef moduleDef;
        Path moduleDefFile = moduleDirectory.toPath().resolve("module.def");
        try {
            moduleDef = ModuleDef.read(moduleDefFile);
        } catch (IOException e) {
            throw new MojoExecutionException("cannot read " + moduleDefFile, e);
        }
        return new ModuleCoordinates(provided, moduleMappings, defaultGroupId,
                managedVersions ? null : dependencyVersion).resolve(moduleDef.requires());
    }

    private EngineArtifacts resolveEngine() throws MojoExecutionException {
        try {
            return new EngineResolver(repositorySystem, repositorySession, remoteRepositories == null
                    ? List.of() : remoteRepositories)
                    .resolve(PluginDefaults.requireEngineVersion(engineVersion), workDirectory.toPath());
        } catch (EngineResolutionException e) {
            throw new MojoExecutionException(e.getMessage(), e);
        }
    }

    /** The union of two name collections as a sorted, unmodifiable set; null collections count as empty. */
    static Set<String> union(Collection<String> a, Collection<String> b) {
        Set<String> result = new TreeSet<>();
        if (a != null) {
            result.addAll(a);
        }
        if (b != null) {
            result.addAll(b);
        }
        return Collections.unmodifiableSet(result);
    }

    /**
     * Human-readable differences from {@code actual} (the pom) to {@code wanted} (module.def), one line each:
     * {@code + g:a:v} to add, {@code - g:a:v} to remove, {@code ~ g:a: old -> new} to change a version.
     * Empty when the lists match. Matching is by coordinate first, then by groupId:artifactId.
     */
    static List<String> differenceLines(List<Coordinate> wanted, List<Coordinate> actual) {
        List<Coordinate> remaining = new ArrayList<>(actual);
        List<String> lines = new ArrayList<>();
        for (Coordinate w : wanted) {
            if (remaining.remove(w)) {
                continue;
            }
            int same = indexOfSameArtifact(remaining, w);
            if (same >= 0) {
                Coordinate old = remaining.remove(same);
                lines.add("~ " + w.groupId() + ":" + w.artifactId() + ": " + old.version() + " -> " + w.version());
            } else {
                lines.add("+ " + w);
            }
        }
        for (Coordinate leftover : remaining) {
            lines.add("- " + leftover);
        }
        return lines;
    }

    /**
     * Describes how the pom's Magik dependencies differ from the wanted ones: both lists, then the differences.
     */
    static String describeDifference(List<Coordinate> wanted, List<Coordinate> actual) {
        StringBuilder b = new StringBuilder();
        b.append("  wanted (module.def): ").append(format(wanted)).append('\n');
        b.append("  actual (pom.xml):    ").append(format(actual)).append('\n');
        for (String line : differenceLines(wanted, actual)) {
            b.append("  ").append(line).append('\n');
        }
        return b.toString();
    }

    private static int indexOfSameArtifact(List<Coordinate> list, Coordinate c) {
        for (int i = 0; i < list.size(); i++) {
            Coordinate other = list.get(i);
            if (other.groupId().equals(c.groupId()) && other.artifactId().equals(c.artifactId())) {
                return i;
            }
        }
        return -1;
    }

    private static String format(List<Coordinate> coordinates) {
        if (coordinates.isEmpty()) {
            return "[]";
        }
        StringBuilder b = new StringBuilder("[");
        for (Coordinate c : coordinates) {
            if (b.length() > 1) {
                b.append(", ");
            }
            b.append(c);
        }
        return b.append(']').toString();
    }
}
