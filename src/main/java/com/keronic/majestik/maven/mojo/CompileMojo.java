package com.keronic.majestik.maven.mojo;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;

import org.apache.maven.artifact.Artifact;
import org.apache.maven.execution.MavenSession;
import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugin.MojoFailureException;
import org.apache.maven.plugins.annotations.Component;
import org.apache.maven.plugins.annotations.LifecyclePhase;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;
import org.apache.maven.plugins.annotations.ResolutionScope;
import org.apache.maven.project.MavenProject;
import org.apache.maven.toolchain.ToolchainManager;
import org.eclipse.aether.RepositorySystem;
import org.eclipse.aether.RepositorySystemSession;
import org.eclipse.aether.repository.RemoteRepository;

import com.keronic.majestik.maven.engine.BuildStamp;
import com.keronic.majestik.maven.engine.CompRootStager;
import com.keronic.majestik.maven.engine.DriverWriter;
import com.keronic.majestik.maven.PluginDefaults;
import com.keronic.majestik.maven.engine.EngineArtifacts;
import com.keronic.majestik.maven.engine.ModuleJars;
import com.keronic.majestik.maven.engine.PreloadOrder;
import com.keronic.majestik.maven.engine.EngineLibs;
import com.keronic.majestik.maven.engine.EngineFailureException;
import com.keronic.majestik.maven.engine.EngineLauncher;
import com.keronic.majestik.maven.engine.EngineLauncher.LaunchResult;
import com.keronic.majestik.maven.engine.FastStart;
import com.keronic.majestik.maven.engine.EngineResolutionException;
import com.keronic.majestik.maven.engine.EngineResolver;
import com.keronic.majestik.maven.engine.MunitRelease;
import com.keronic.majestik.maven.engine.TestDrivers;
import com.keronic.majestik.maven.engine.LoadList;
import com.keronic.majestik.maven.engine.LoadList.LoadListException;
import com.keronic.majestik.maven.engine.JavaSelector;
import com.keronic.majestik.maven.engine.JavaSelector.Selection;
import com.keronic.majestik.maven.engine.ModuleJars;
import com.keronic.majestik.maven.engine.RuntimeAssembler.JarEntry;
import com.keronic.majestik.maven.moduledef.ModuleDef;

/**
 * Compiles the SW module in {@code moduleDirectory} into a Majestik module jar by running the
 * engine's {@code generic_builder} in a forked JVM.
 *
 * <p>Steps (docs/architecture.md): resolve the engine, stage comp_root, write the driver, fork, check output.
 * Dependency modules (magik-module artifacts) are copied with the engine into {@code engine-libs/}, put on the
 * forked JVM's classpath, and loaded by the driver before the build, since a module may extend their exemplars at
 * compile time. When the build stamp ({@link BuildStamp}) matches and the jar exists, the staging and the fork are
 * skipped.
 */
@Mojo(name = "compile", defaultPhase = LifecyclePhase.COMPILE,
        requiresDependencyResolution = ResolutionScope.COMPILE, threadSafe = true)
public class CompileMojo extends AbstractMojo {

    /** Key of the project context value holding the compiled module jar path, read by package-module. */
    public static final String MODULE_JAR_CONTEXT_KEY = "magik.moduleJar";

    /** Dependency scopes whose module jars the build needs (test and the rest are not compile inputs). */
    private static final Set<String> MODULE_DEPENDENCY_SCOPES = Set.of("compile", "runtime", "provided");

    @Parameter(defaultValue = "${project}", readonly = true, required = true)
    private MavenProject project;

    @Parameter(defaultValue = "${session}", readonly = true, required = true)
    private MavenSession session;

    @Component
    private RepositorySystem repositorySystem;

    @Component
    private ToolchainManager toolchainManager;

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

    /** Version of this plugin; part of the build stamp, so upgrading the plugin rebuilds. */
    @Parameter(defaultValue = "${plugin.version}", readonly = true)
    private String pluginVersion;

    /** Working directory for comp_root, the driver, the build stamp and the engine's output jar. */
    @Parameter(defaultValue = "${project.build.directory}/magik", required = true)
    private File workDirectory;

    @Parameter(property = "magik.skip", defaultValue = "false")
    private boolean skip;

    /** Compile even when the build stamp says the module is up to date. */
    @Parameter(property = "magik.force", defaultValue = "false")
    private boolean force;

    /**
     * {@code java} executable that forks the engine. Default: the JDK toolchain of the build, else the JVM
     * running Maven.
     */
    @Parameter(property = "magik.java")
    private String javaExecutable;

    /** Extra JVM arguments for the forked engine JVM, e.g. {@code -Xmx2g}. */
    @Parameter(property = "magik.jvmArgs")
    private List<String> jvmArgs;

    /** Adds {@code -Dmagik.debug.throw=true} to the engine JVM so engine errors throw instead of being swallowed. */
    @Parameter(property = "magik.debug", defaultValue = "false")
    private boolean debug;

    /**
     * Starts the engine JVM faster: C1 only, SerialGC and an AppCDS archive under {@code target/magik/cds/}
     * (see {@link FastStart}). Does not change the output, so it is not part of the build stamp. Cannot be combined
     * with {@code magik.jvmArgs} that set the GC, the JIT tier or CDS.
     */
    @Parameter(property = "magik.fastStart", defaultValue = "false")
    private boolean fastStart;

    @Override
    public void execute() throws MojoExecutionException, MojoFailureException {
        if (skip) {
            getLog().info("Skipping Magik compile");
            return;
        }
        try {
            compile();
        } catch (LoadListException e) {
            throw new MojoFailureException(e.getMessage());
        } catch (EngineFailureException | EngineResolutionException | IOException
                | IllegalArgumentException | IllegalStateException e) {
            throw new MojoExecutionException(e.getMessage(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new MojoExecutionException("Interrupted while compiling Magik module", e);
        }
    }

    private void compile() throws IOException, EngineResolutionException, EngineFailureException,
            InterruptedException, MojoExecutionException, LoadListException {
        Path moduleDir = moduleDirectory.toPath().toAbsolutePath().normalize();
        ModuleDef def = ModuleDef.read(moduleDir.resolve("module.def"));
        if (LoadList.isSourceless(moduleDir)) {
            getLog().warn("module '" + def.name() + "' has no load_list.txt; building a source-less module");
        }
        LoadList.validate(moduleDir);
        Path work = workDirectory.toPath().toAbsolutePath().normalize();

        EngineArtifacts engine = new EngineResolver(repositorySystem, repositorySystemSession, remoteRepositories)
                .resolve(PluginDefaults.requireEngineVersion(engineVersion), work);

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

        List<String> engineJvmArgs = new ArrayList<>(jvmArgs == null ? List.of() : jvmArgs);
        if (debug) {
            engineJvmArgs.add("-Dmagik.debug.throw=true");
        }

        List<JarEntry> dependencyJars = new ArrayList<>();
        List<String> preloadModules = new ArrayList<>();
        Map<String, List<String>> preloadRequires = new HashMap<>();
        for (Artifact dep : moduleDependencies()) {
            Path file = dependencyFile(dep);
            dependencyJars.add(new JarEntry(ModuleJars.jarFileName(file), file));
            String name = ModuleJars.moduleName(file);
            preloadModules.add(name);
            preloadRequires.put(name, PreloadOrder.magikModuleRequires(file));
        }
        // The engine refuses a module whose requirement is not loaded yet; Maven's artifact order is not dependency order.
        preloadModules = PreloadOrder.sort(preloadModules, preloadRequires);

        Path libs = work.resolve("libs");
        Path jar = ModuleJars.resolveOutput(libs, def.jarBase());
        SortedMap<String, String> settings = new TreeMap<>();
        settings.put("engine", engine.version());
        settings.put("plugin", String.valueOf(pluginVersion));
        settings.put("product", productName);
        settings.put("group", String.valueOf(group));
        settings.put("jvmArgs", String.join(" ", engineJvmArgs));
        String stamp = BuildStamp.compute(moduleDir, work, engine.builder(), productDef, settings, dependencyJars);

        if (!force && stamp.equals(BuildStamp.read(work).orElse(null)) && Files.isRegularFile(jar)) {
            getLog().info("Magik module '" + def.name() + "' is up to date");
            project.setContextValue(MODULE_JAR_CONTEXT_KEY, jar.toString());
            return;
        }
        // magik.fastStart is deliberately left out of the settings: it does not change the output.
        // A failed build must not leave a stamp that still matches the old output.
        BuildStamp.delete(work);

        Path compRoot = work.resolve("comp_root");
        CompRootStager.stage(moduleDir, def, productName, group, compRoot, productDef, isTestModule(def));

        Path libsDir = work.resolve("libs");
        Files.createDirectories(libsDir);
        Files.deleteIfExists(libs.resolve(def.jarBase() + ".jar"));
        Files.deleteIfExists(libs.resolve(def.jarBase() + "-1.jar"));

        List<Path> classpath = EngineLibs.stage(work.resolve("engine-libs"), engine.majestikJar(), dependencyJars);
        Path driver = isTestModule(def)
                // generic_builder.build_one skips *_test modules, so their sources are compiled from the group directory
                ? TestDrivers.writeCompile(work.resolve("driver.magik"), engine.builder(),
                        compRoot.resolve(productName).resolve(group), libsDir, def.name(), def.jarBase(), preloadModules)
                : DriverWriter.write(work.resolve("driver.magik"), engine.builder(), compRoot,
                        libsDir, def.name(), preloadModules);

        Selection java = JavaSelector.select(javaExecutable,
                () -> ToolchainJava.jdkJava(toolchainManager, session), EngineLauncher.defaultJava());
        logJavaSelection(java);
        List<String> launchArgs = FastStart.withFastStart(fastStart, engineJvmArgs, Path.of(java.java()), work,
                engine.version(), classpath, message -> getLog().info(message));
        List<String> command = EngineLauncher.command(Path.of(java.java()), classpath, launchArgs, driver);
        getLog().info("Compiling Magik module '" + def.name() + "' with engine " + engine.version());
        LaunchResult result = EngineLauncher.run(command, work, line -> getLog().info("[engine] " + line));
        EngineLauncher.check(result, def.name());

        jar = ModuleJars.resolveOutput(libs, def.jarBase());
        if (!Files.isRegularFile(jar)) {
            throw new MojoExecutionException("Engine did not produce the module jar " + jar);
        }
        BuildStamp.write(work, stamp);
        project.setContextValue(MODULE_JAR_CONTEXT_KEY, jar.toString());
        getLog().info("Module jar: " + jar);
    }

    /**
     * True for a sibling {@code <module>_test} module: the {@code _test} name, or the {@code magik-test} packaging.
     * Such a module is compiled from its sources by the test compile driver and run by {@code magik:test}.
     */
    boolean isTestModule(ModuleDef def) {
        return def.name().endsWith("_test") || MunitRelease.TEST_PACKAGING.equals(project.getPackaging());
    }

    /** The magik-module artifacts of the project's compile, runtime and provided classpath, transitive ones included. */
    private List<Artifact> moduleDependencies() {
        List<Artifact> out = new ArrayList<>();
        for (Artifact a : project.getArtifacts()) {
            if (AssembleMojo.MAGIK_MODULE_TYPE.equals(a.getType()) && MODULE_DEPENDENCY_SCOPES.contains(a.getScope())) {
                out.add(a);
            }
        }
        return out;
    }

    private static Path dependencyFile(Artifact dep) throws MojoExecutionException {
        if (dep.getFile() == null) {
            throw new MojoExecutionException("module dependency " + dep.getId() + " has no file; was it resolved?");
        }
        return dep.getFile().toPath();
    }

    private void logJavaSelection(Selection java) {
        getLog().debug("Engine java (" + java.source().name().toLowerCase(Locale.ROOT) + "): " + java.java());
        if (java.source() != JavaSelector.Source.DEFAULT) {
            getLog().info("Using " + java.source().name().toLowerCase(Locale.ROOT) + " java for the engine: "
                    + java.java());
        }
    }
}
