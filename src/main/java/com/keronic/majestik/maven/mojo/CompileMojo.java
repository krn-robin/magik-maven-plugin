package com.keronic.majestik.maven.mojo;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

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

import com.keronic.majestik.maven.engine.CompRootStager;
import com.keronic.majestik.maven.engine.DriverWriter;
import com.keronic.majestik.maven.engine.EngineArtifacts;
import com.keronic.majestik.maven.engine.EngineFailureException;
import com.keronic.majestik.maven.engine.EngineLauncher;
import com.keronic.majestik.maven.engine.EngineLauncher.LaunchResult;
import com.keronic.majestik.maven.engine.EngineResolutionException;
import com.keronic.majestik.maven.engine.EngineResolver;
import com.keronic.majestik.maven.moduledef.ModuleDef;

/**
 * Compiles the SW module in {@code moduleDirectory} into a Majestik module jar by running the
 * engine's {@code generic_builder} in a forked JVM.
 *
 * <p>Steps (docs/architecture.md): resolve the engine, stage comp_root, write the driver, fork, check output.
 */
@Mojo(name = "compile", defaultPhase = LifecyclePhase.COMPILE,
        requiresDependencyResolution = ResolutionScope.COMPILE, threadSafe = true)
public class CompileMojo extends AbstractMojo {

    /** Key of the project context value holding the compiled module jar path, read by package-module. */
    public static final String MODULE_JAR_CONTEXT_KEY = "magik.moduleJar";

    @Parameter(defaultValue = "${project}", readonly = true, required = true)
    private MavenProject project;

    @Component
    private RepositorySystem repositorySystem;

    @Parameter(defaultValue = "${repositorySystemSession}", readonly = true, required = true)
    private RepositorySystemSession repositorySystemSession;

    @Parameter(defaultValue = "${project.remoteProjectRepositories}", readonly = true, required = true)
    private List<RemoteRepository> remoteRepositories;

    /** Directory holding module.def, load_list.txt and source/ (docs/decisions/0002). */
    @Parameter(property = "magik.moduleDirectory", defaultValue = "${project.basedir}", required = true)
    private File moduleDirectory;

    /** Product the module is staged under; ends up in the jar manifest. Defaults to the nearest product.def. */
    @Parameter(property = "magik.product")
    private String product;

    /** Group directory used when staging comp_root. Must not be "build" or "test". */
    @Parameter(property = "magik.group", defaultValue = "modules")
    private String group;

    /** Engine release to compile with (docs/decisions/0005). */
    @Parameter(property = "magik.engineVersion", defaultValue = "${majestik.engine.version}")
    private String engineVersion;

    /** Working directory for comp_root, the driver and the engine's output jar. */
    @Parameter(defaultValue = "${project.build.directory}/magik", required = true)
    private File workDirectory;

    @Parameter(property = "magik.skip", defaultValue = "false")
    private boolean skip;

    /** Extra JVM arguments for the forked engine JVM, e.g. {@code -Xmx2g}. */
    @Parameter(property = "magik.jvmArgs")
    private List<String> jvmArgs;

    /** Adds {@code -Dmagik.debug.throw=true} to the engine JVM so engine errors throw instead of being swallowed. */
    @Parameter(property = "magik.debug", defaultValue = "false")
    private boolean debug;

    @Override
    public void execute() throws MojoExecutionException {
        if (skip) {
            getLog().info("Skipping Magik compile");
            return;
        }
        try {
            compile();
        } catch (EngineFailureException | EngineResolutionException | IOException
                | IllegalArgumentException | IllegalStateException e) {
            throw new MojoExecutionException(e.getMessage(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new MojoExecutionException("Interrupted while compiling Magik module", e);
        }
    }

    private void compile() throws IOException, EngineResolutionException, EngineFailureException,
            InterruptedException, MojoExecutionException {
        Path moduleDir = moduleDirectory.toPath().toAbsolutePath().normalize();
        ModuleDef def = ModuleDef.read(moduleDir.resolve("module.def"));
        Path work = workDirectory.toPath().toAbsolutePath().normalize();

        EngineArtifacts engine = new EngineResolver(repositorySystem, repositorySystemSession, remoteRepositories)
                .resolve(engineVersion, work);

        Optional<Path> productDef = Optional.empty();
        String productName;
        if (product != null && !product.isBlank()) {
            productName = product;
        } else {
            Optional<Path> found = CompRootStager.findProductDef(moduleDir);
            if (found.isPresent()) {
                productDef = found;
                productName = CompRootStager.productName(found.get());
            } else {
                productName = project.getArtifactId().replace('-', '_');
            }
        }
        Path compRoot = work.resolve("comp_root");
        CompRootStager.stage(moduleDir, def, productName, group, compRoot, productDef);

        Path libsDir = work.resolve("libs");
        Files.createDirectories(libsDir);
        Path jar = libsDir.resolve(def.jarBase() + ".jar");
        Files.deleteIfExists(jar);

        Path driver = DriverWriter.write(work.resolve("driver.magik"), engine.builder(), compRoot, libsDir,
                def.name());

        List<String> engineJvmArgs = new ArrayList<>(jvmArgs == null ? List.of() : jvmArgs);
        if (debug) {
            engineJvmArgs.add("-Dmagik.debug.throw=true");
        }
        List<String> command = EngineLauncher.command(EngineLauncher.defaultJava(),
                List.of(engine.majestikJar()), engineJvmArgs, driver);
        getLog().info("Compiling Magik module '" + def.name() + "' with engine " + engine.version());
        LaunchResult result = EngineLauncher.run(command, work, line -> getLog().info("[engine] " + line));
        EngineLauncher.check(result, def.name());

        if (!Files.isRegularFile(jar)) {
            throw new MojoExecutionException("Engine did not produce the module jar " + jar);
        }
        project.setContextValue(MODULE_JAR_CONTEXT_KEY, jar.toString());
        getLog().info("Module jar: " + jar);
    }
}
