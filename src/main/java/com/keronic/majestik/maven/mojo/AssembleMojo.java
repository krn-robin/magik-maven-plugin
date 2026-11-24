package com.keronic.majestik.maven.mojo;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import org.apache.maven.artifact.Artifact;
import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugins.annotations.Component;
import org.apache.maven.plugins.annotations.LifecyclePhase;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;
import org.apache.maven.plugins.annotations.ResolutionScope;
import org.apache.maven.project.MavenProject;
import org.eclipse.aether.RepositorySystem;
import org.eclipse.aether.RepositorySystemSession;
import org.eclipse.aether.repository.RemoteRepository;

import com.keronic.majestik.maven.PluginDefaults;
import com.keronic.majestik.maven.engine.EngineArtifacts;
import com.keronic.majestik.maven.engine.EngineResolutionException;
import com.keronic.majestik.maven.engine.EngineResolver;
import com.keronic.majestik.maven.engine.ModuleJars;
import com.keronic.majestik.maven.engine.RuntimeAssembler;
import com.keronic.majestik.maven.engine.RuntimeAssembler.JarEntry;
import com.keronic.majestik.maven.moduledef.ModuleDef;

/**
 * Stopgap runtime layout: copies {@code majestik.jar}, the module jars of the runtime dependencies and (for a
 * magik-module project) its own jar into {@code assembleDirectory}, plus a {@code run.sh}. Needed until the
 * engine loads module jars from the classpath (docs/reports/2026-11-21-dependency-loading-spike.md).
 *
 * <p>Not bound to the default lifecycle: bind it in a pom or run {@code mvn magik:assemble}.
 */
@Mojo(name = "assemble", defaultPhase = LifecyclePhase.PACKAGE,
        requiresDependencyResolution = ResolutionScope.RUNTIME, threadSafe = true)
public class AssembleMojo extends AbstractMojo {

    static final String MAGIK_MODULE_TYPE = "magik-module";
    static final String MAGIK_MODULE_PACKAGING = "magik-module";

    @Parameter(defaultValue = "${project}", readonly = true, required = true)
    private MavenProject project;

    @Component
    private RepositorySystem repositorySystem;

    @Parameter(defaultValue = "${repositorySystemSession}", readonly = true, required = true)
    private RepositorySystemSession repositorySystemSession;

    @Parameter(defaultValue = "${project.remoteProjectRepositories}", readonly = true, required = true)
    private List<RemoteRepository> remoteRepositories;

    /** Directory holding module.def; used for the project's own jar name. */
    @Parameter(property = "magik.moduleDirectory", defaultValue = "${project.basedir}", required = true)
    private File moduleDirectory;

    /** Engine release whose majestik.jar is copied (docs/decisions/0005). */
    @Parameter(property = "magik.engineVersion", defaultValue = "${majestik.engine.version}")
    private String engineVersion;

    /** Working directory for the engine resolution, as for magik:compile. */
    @Parameter(property = "magik.workDirectory", defaultValue = "${project.build.directory}/magik")
    private File workDirectory;

    /** Directory that is recreated and filled with the runnable runtime. */
    @Parameter(property = "magik.assembleDirectory", defaultValue = "${project.build.directory}/magik-runtime",
            required = true)
    private File assembleDirectory;

    @Override
    public void execute() throws MojoExecutionException {
        try {
            assemble();
        } catch (EngineResolutionException | IOException | IllegalArgumentException e) {
            throw new MojoExecutionException(e.getMessage(), e);
        }
    }

    private void assemble() throws IOException, EngineResolutionException, MojoExecutionException {
        EngineArtifacts engine = new EngineResolver(repositorySystem, repositorySystemSession, remoteRepositories)
                .resolve(PluginDefaults.requireEngineVersion(engineVersion), workDirectory.toPath().toAbsolutePath().normalize());

        List<JarEntry> modules = new ArrayList<>();
        List<JarEntry> libs = new ArrayList<>();
        List<Artifact> artifacts = new ArrayList<>(project.getArtifacts());
        artifacts.sort(Comparator.comparing(Artifact::getArtifactId).thenComparing(Artifact::getVersion));
        for (Artifact artifact : artifacts) {
            Path file = fileOf(artifact);
            if (MAGIK_MODULE_TYPE.equals(artifact.getType())) {
                modules.add(new JarEntry(ModuleJars.jarFileName(file), file));
            } else {
                libs.add(new JarEntry(file.getFileName().toString(), file));
            }
        }

        if (MAGIK_MODULE_PACKAGING.equals(project.getPackaging())) {
            Path own = project.getArtifact() == null || project.getArtifact().getFile() == null
                    ? null : project.getArtifact().getFile().toPath();
            if (own != null && Files.isRegularFile(own)) {
                Path moduleDef = moduleDirectory.toPath().resolve("module.def");
                modules.add(new JarEntry(ModuleDef.read(moduleDef).jarBase() + ".jar", own));
            } else {
                getLog().warn("Project jar not found; the project's own module jar is not copied"
                        + " (run package first)");
            }
        }

        Path outDir = assembleDirectory.toPath().toAbsolutePath().normalize();
        String command = RuntimeAssembler.assemble(outDir, engine.majestikJar(), modules, libs);
        getLog().info("Assembled runtime " + outDir + " with engine " + engine.version() + ": "
                + modules.size() + " module jar(s), " + libs.size() + " lib jar(s)");
        getLog().info("Equivalent command: " + command);
        getLog().info("Run it with: " + outDir.resolve(RuntimeAssembler.RUN_SCRIPT));
    }

    private static Path fileOf(Artifact artifact) throws MojoExecutionException {
        File file = artifact.getFile();
        if (file == null) {
            throw new MojoExecutionException("runtime dependency " + artifact.getId() + " has no file; was it resolved?");
        }
        return file.toPath();
    }
}
