package com.keronic.majestik.maven.mojo;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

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

import com.keronic.majestik.maven.PluginDefaults;
import com.keronic.majestik.maven.engine.CompiledBootstrap;
import com.keronic.majestik.maven.engine.EngineArtifacts;
import com.keronic.majestik.maven.engine.EngineLauncher;
import com.keronic.majestik.maven.engine.EngineLauncher.LaunchResult;
import com.keronic.majestik.maven.engine.EngineLibs;
import com.keronic.majestik.maven.engine.FastStart;
import com.keronic.majestik.maven.engine.EngineResolutionException;
import com.keronic.majestik.maven.engine.EngineResolver;
import com.keronic.majestik.maven.engine.JavaSelector;
import com.keronic.majestik.maven.engine.JavaSelector.Selection;
import com.keronic.majestik.maven.engine.ModuleJars;
import com.keronic.majestik.maven.engine.MunitRelease;
import com.keronic.majestik.maven.engine.RuntimeAssembler.JarEntry;
import com.keronic.majestik.maven.engine.SurefireReport;
import com.keronic.majestik.maven.engine.TestDrivers;
import com.keronic.majestik.maven.engine.TestResults;
import com.keronic.majestik.maven.moduledef.ModuleDef;

/**
 * Runs the munit test cases of a {@code <module>_test} project (packaging {@code magik-test}) in a forked engine JVM.
 *
 * <p>The munit jar comes from the engine release ({@code com.keronic.majestik:munit:<engineVersion>}). The forked JVM gets
 * munit, the module's dependency jars and the test module's jar (built by {@code magik:compile}), starts munit's
 * transients, loads each dependency and runs the test cases named by the {@code test} stanza of module.def. Results
 * are written to {@code surefire-reports/TEST-<module>.xml}. The build fails on a failure, an error, a missing SUMMARY
 * or sentinel, or a non-zero JVM exit, unless {@code maven.test.failure.ignore} is set.
 * See docs/reports/2026-11-24-munit-test-spike.md.
 */
@Mojo(name = "test", defaultPhase = LifecyclePhase.TEST,
        requiresDependencyResolution = ResolutionScope.TEST, threadSafe = true)
public class TestMojo extends AbstractMojo {

    /** Dependency scopes whose module jars the test run needs. */
    private static final Set<String> TEST_DEPENDENCY_SCOPES = Set.of("compile", "runtime", "provided", "test");

    /** Lines of engine output shown when the run did not complete. */
    private static final int TAIL_LINES = 20;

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

    /** Directory holding module.def, load_list.txt and source/ of the test module. */
    @Parameter(property = "magik.moduleDirectory", defaultValue = "${project.basedir}", required = true)
    private File moduleDirectory;

    /** Engine release to run the tests with; also supplies munit (docs/decisions/0005). */
    @Parameter(property = "magik.engineVersion", defaultValue = "${majestik.engine.version}")
    private String engineVersion;

    /** Working directory shared with magik:compile (libs/ holds the test jar). */
    @Parameter(defaultValue = "${project.build.directory}/magik", required = true)
    private File workDirectory;

    /** Where the JUnit-style report is written. */
    @Parameter(defaultValue = "${project.build.directory}/surefire-reports", required = true)
    private File reportsDirectory;

    /** Skips the test run ({@code magik:test} only; the test module is still compiled). */
    @Parameter(property = "skipTests", defaultValue = "false")
    private boolean skipTests;

    /** Same as {@link #skipTests}, the Maven standard flag. */
    @Parameter(property = "maven.test.skip", defaultValue = "false")
    private boolean mavenTestSkip;

    /** Reports failures and errors as warnings and lets the build continue. */
    @Parameter(property = "maven.test.failure.ignore", defaultValue = "false")
    private boolean testFailureIgnore;

    /** {@code java} executable that forks the engine (see {@link CompileMojo#javaExecutable}). */
    @Parameter(property = "magik.java")
    private String javaExecutable;

    /** Extra JVM arguments for the forked engine JVM. */
    @Parameter(property = "magik.jvmArgs")
    private List<String> jvmArgs;

    /** Adds {@code -Dmagik.debug.throw=true} to the engine JVM. */
    @Parameter(property = "magik.debug", defaultValue = "false")
    private boolean debug;

    /** Starts the engine JVM faster; same as {@link CompileMojo#fastStart}. */
    @Parameter(property = "magik.fastStart", defaultValue = "false")
    private boolean fastStart;

    @Override
    public void execute() throws MojoExecutionException, MojoFailureException {
        if (skipTests || mavenTestSkip) {
            getLog().info("Skipping Magik tests");
            return;
        }
        try {
            runTests();
        } catch (IllegalArgumentException | IllegalStateException | EngineResolutionException | IOException e) {
            throw new MojoExecutionException(e.getMessage(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new MojoExecutionException("Interrupted while running Magik tests", e);
        }
    }

    private void runTests() throws IOException, EngineResolutionException, InterruptedException,
            MojoExecutionException, MojoFailureException {
        Path moduleDir = moduleDirectory.toPath().toAbsolutePath().normalize();
        ModuleDef def = ModuleDef.read(moduleDir.resolve("module.def"));
        String module = def.name();
        List<String> testCases = def.testCases();
        if (testCases.isEmpty()) {
            throw new MojoFailureException("module '" + module + "' names no test cases: add a test stanza with"
                    + " args <test_case> to module.def");
        }
        Path work = workDirectory.toPath().toAbsolutePath().normalize();
        Path testJar = testJar(def, work);

        EngineArtifacts engine = new EngineResolver(repositorySystem, repositorySystemSession, remoteRepositories)
                .resolve(PluginDefaults.requireEngineVersion(engineVersion), work, true);

        List<JarEntry> entries = new ArrayList<>();
        entries.add(new JarEntry(MunitRelease.JAR_NAME, engine.munitJar()));
        List<String> preloadModules = new ArrayList<>();
        for (Artifact dep : moduleDependencies()) {
            Path file = dependencyFile(dep);
            entries.add(new JarEntry(ModuleJars.jarFileName(file), file));
            preloadModules.add(ModuleJars.moduleName(file));
        }
        entries.add(new JarEntry(ModuleJars.jarFileName(testJar), testJar));

        Path runDir = work.resolve("test-run");
        List<Path> classpath = EngineLibs.stage(runDir.resolve("engine-libs"), engine.majestikJar(), entries);
        Path driver = TestDrivers.writeRun(runDir.resolve("run-tests.magik"), module, preloadModules, testCases,
                CompiledBootstrap.transientPrefix(engine.munitJar()), CompiledBootstrap.transientPrefix(testJar));

        Selection java = JavaSelector.select(javaExecutable,
                () -> ToolchainJava.jdkJava(toolchainManager, session), EngineLauncher.defaultJava());
        List<String> engineJvmArgs = new ArrayList<>(jvmArgs == null ? List.of() : jvmArgs);
        if (debug) {
            engineJvmArgs.add("-Dmagik.debug.throw=true");
        }
        List<String> launchArgs = FastStart.withFastStart(fastStart, engineJvmArgs, Path.of(java.java()), work,
                engine.version(), classpath, message -> getLog().info(message));
        List<String> command = EngineLauncher.command(Path.of(java.java()), classpath, launchArgs, driver);
        getLog().info("Running Magik tests of '" + module + "' (" + String.join(", ", testCases)
                + ") with engine " + engine.version());
        LaunchResult result = EngineLauncher.run(command, runDir, line -> getLog().info("[test] " + line));

        TestResults results = TestResults.parse(result.lines(), module);
        Path report = SurefireReport.write(reportsDirectory.toPath().resolve("TEST-" + module + ".xml"), module, results);
        logSummary(results, report);

        List<String> problems = new ArrayList<>(results.problems());
        if (result.exitCode() != 0) {
            problems.add(0, "engine exited with code " + result.exitCode());
        }
        if (problems.isEmpty()) {
            return;
        }
        if (!results.completed() || result.exitCode() != 0) {
            logTail(result);
        }
        String message = "Magik tests of '" + module + "' failed: " + String.join("; ", problems)
                + " (report: " + report + ")";
        if (testFailureIgnore) {
            getLog().error(message + " -- ignored (maven.test.failure.ignore)");
            return;
        }
        throw new MojoFailureException(message);
    }

    /** The test module's jar: from magik:compile in this build, else where compile puts it. */
    private Path testJar(ModuleDef def, Path work) throws MojoExecutionException {
        Object fromCompile = project.getContextValue(CompileMojo.MODULE_JAR_CONTEXT_KEY);
        Path jar;
        if (fromCompile instanceof String path && !path.isBlank()) {
            jar = Path.of(path);
        } else {
            try {
                jar = ModuleJars.resolveOutput(work.resolve("libs"), def.jarBase());
            } catch (IllegalArgumentException e) {
                throw new MojoExecutionException(e.getMessage(), e);
            }
        }
        if (!Files.isRegularFile(jar)) {
            throw new MojoExecutionException("Test module jar not found at " + jar
                    + " -- run magik:compile first (it runs before test in the lifecycle)");
        }
        return jar;
    }

    private void logSummary(TestResults results, Path report) {
        int failures = results.failures();
        int errors = results.errors();
        getLog().info("Tests run: " + results.cases().size() + ", Failures: " + failures + ", Errors: " + errors
                + ", Skipped: 0");
        for (TestResults.Case c : results.cases()) {
            if (c.status() != TestResults.Status.PASS) {
                getLog().error("  " + c.className() + "." + c.name() + " " + c.status().name().toLowerCase(Locale.ROOT)
                        + ": " + c.detail());
            }
        }
        getLog().info("Test report: " + report);
    }

    private void logTail(LaunchResult result) {
        List<String> lines = result.lines();
        int from = Math.max(0, lines.size() - TAIL_LINES);
        getLog().error("last " + (lines.size() - from) + " output lines of the test run:");
        for (String line : lines.subList(from, lines.size())) {
            getLog().error(line);
        }
    }

    /** The magik-module artifacts of the test classpath, transitive ones included. */
    private List<Artifact> moduleDependencies() {
        List<Artifact> out = new ArrayList<>();
        for (Artifact a : project.getArtifacts()) {
            if (AssembleMojo.MAGIK_MODULE_TYPE.equals(a.getType()) && TEST_DEPENDENCY_SCOPES.contains(a.getScope())) {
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
}
