package com.keronic.majestik.maven.mojo;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import com.keronic.majestik.maven.PluginDefaults;
import com.keronic.majestik.maven.deps.Coordinate;
import com.keronic.majestik.maven.deps.ModuleCoordinates;
import com.keronic.majestik.maven.deps.PomDependencyEditor;
import com.keronic.majestik.maven.deps.UnmappedModuleException;
import com.keronic.majestik.maven.engine.EngineArtifacts;
import com.keronic.majestik.maven.engine.EngineModules;
import com.keronic.majestik.maven.engine.EngineResolutionException;
import com.keronic.majestik.maven.engine.EngineResolver;
import com.keronic.majestik.maven.generate.PomTemplates;
import com.keronic.majestik.maven.generate.ProductScanner;
import com.keronic.majestik.maven.generate.ProductScanner.Module;
import com.keronic.majestik.maven.generate.ProductScanner.Scan;
import com.keronic.majestik.maven.moduledef.ModuleDef;

import org.apache.maven.RepositoryUtils;
import org.apache.maven.execution.MavenSession;
import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugin.MojoFailureException;
import org.apache.maven.plugin.descriptor.PluginDescriptor;
import org.apache.maven.plugins.annotations.Component;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;
import org.eclipse.aether.RepositorySystem;
import org.eclipse.aether.RepositorySystemSession;
import org.eclipse.aether.repository.RemoteRepository;

/**
 * Converts an existing Smallworld product tree into a Maven reactor (docs/decisions/0001): a product aggregator
 * {@code pom.xml} plus one {@code pom.xml} per module, with the Magik dependencies derived from module.def
 * {@code requires} (docs/decisions/0003). Runs without a project:
 * {@code mvn com.keronic.majestik:magik-maven-plugin:<v>:generate-poms -Dmagik.productDirectory=... -Dmagik.groupId=...}.
 *
 * <p>It never edits module.def, and it keeps any pom that already exists unless {@code magik.overwrite} is set.
 */
@Mojo(name = "generate-poms", requiresProject = false, threadSafe = true)
public class GeneratePomsMojo extends AbstractMojo {

    /** The product root: the directory holding product.def. Its pom.xml is the aggregator. */
    @Parameter(property = "magik.productDirectory", defaultValue = "${basedir}", required = true)
    private File productDirectory;

    /** groupId for the aggregator and every module (modules without a mapping depend on it). */
    @Parameter(property = "magik.groupId", required = true)
    private String groupId;

    /** Version of the aggregator and of every module. */
    @Parameter(property = "magik.version", defaultValue = "1.0.0-SNAPSHOT", required = true)
    private String version;

    /** Engine release used to read the engine-provided modules. Defaults to the plugin's own engine version. */
    @Parameter(property = "magik.engineVersion", defaultValue = "${majestik.engine.version}")
    private String engineVersion;

    /** Replace poms that already exist. */
    @Parameter(property = "magik.overwrite", defaultValue = "false")
    private boolean overwrite;

    /** Module name to {@code groupId:artifactId} or {@code groupId:artifactId:version}. */
    @Parameter
    private Map<String, String> moduleMappings;

    /** Module names treated as engine-provided, e.g. modules supplied by another runtime jar. */
    @Parameter
    private List<String> additionalProvidedModules;

    /** Where the engine's builder is extracted. Default: {@code <productDirectory>/target/magik-generate}. */
    @Parameter(property = "magik.workDirectory")
    private File workDirectory;

    @Component
    private RepositorySystem repositorySystem;

    @Parameter(defaultValue = "${repositorySystemSession}", readonly = true, required = true)
    private RepositorySystemSession repositorySession;

    @Parameter(defaultValue = "${session}", readonly = true, required = true)
    private MavenSession session;

    @Parameter(defaultValue = "${plugin}", readonly = true)
    private PluginDescriptor pluginDescriptor;

    @Override
    public void execute() throws MojoExecutionException, MojoFailureException {
        Path product = productRoot();
        Scan scan;
        try {
            scan = ProductScanner.scan(product);
        } catch (IllegalArgumentException e) {
            throw new MojoExecutionException(e.getMessage(), e);
        } catch (IOException e) {
            throw new MojoExecutionException("cannot read the product tree at " + product, e);
        }
        for (String line : scan.skipped()) {
            getLog().info("skipped " + line);
        }
        getLog().info("product " + scan.productName() + ": " + scan.modules().size() + " module(s) in " + product);

        Set<String> productModules = ProductScanner.moduleNames(scan.modules());
        Set<String> provided = provided(product);
        Map<String, String> mappings = moduleMappings == null ? Map.of() : moduleMappings;
        // Versions are written concrete, as sync-dependencies writes them: check-dependencies compares resolved
        // versions, so a literal ${project.version} would read as out of sync.
        ModuleCoordinates coordinates = new ModuleCoordinates(provided, mappings, groupId, version);

        List<String> modulePaths = scan.modules().stream().map(Module::relativePath).toList();
        writePom(product.resolve("pom.xml"), "product aggregator", PomTemplates.aggregator(groupId,
                scan.productName(), version, modulePaths, PluginDefaults.requireEngineVersion(engineVersion),
                pluginGroupId(), pluginArtifactId(), pluginVersion()));

        List<String> notInProduct = new ArrayList<>();
        List<String> notShipping = new ArrayList<>();
        for (Module module : scan.modules()) {
            ModuleDef def = module.def();
            if (!def.name().equals(module.directory())) {
                getLog().warn(module.relativePath() + ": module.def name '" + def.name()
                        + "' differs from the directory name");
            }
            if (!def.shipsInFatJar()) {
                notShipping.add(module.relativePath());
            }
            for (String required : def.requires()) {
                if (!productModules.contains(required) && !provided.contains(required)
                        && !mappings.containsKey(required)) {
                    notInProduct.add(def.name() + " requires " + required);
                }
            }
            Path pom = product.resolve(module.relativePath()).resolve("pom.xml");
            if (Files.exists(pom) && !overwrite) {
                getLog().info("kept existing " + product.relativize(pom));
                continue;
            }
            List<Coordinate> wanted;
            try {
                wanted = coordinates.resolve(def.requires());
            } catch (UnmappedModuleException e) {
                throw new MojoExecutionException(e.getMessage(), e);
            }
            String text = PomTemplates.module(groupId, scan.productName(), version, def.name());
            if (!wanted.isEmpty()) {
                text = PomDependencyEditor.syncMagikDependencies(text, wanted);
            }
            writePom(pom, def.name(), text);
        }

        for (String line : notInProduct) {
            getLog().warn("not in this product, check the coordinates (defaults to " + groupId + ":<name>): " + line);
        }
        if (!notShipping.isEmpty()) {
            getLog().warn("these modules' module.def lacks 'ships_in_fat_jar false', so the plugin's compile rejects"
                    + " them. Add these lines to each module.def (the plugin does not edit it):");
            getLog().warn("    ships_in_fat_jar");
            getLog().warn("    \tfalse");
            getLog().warn("    end");
            for (String path : notShipping) {
                getLog().warn("  " + path);
            }
        }
    }

    private Path productRoot() throws MojoExecutionException {
        File dir = productDirectory == null ? new File(System.getProperty("user.dir")) : productDirectory;
        return dir.toPath().toAbsolutePath().normalize();
    }

    /** Modules the engine provides plus the configured extra ones, as a sorted set. */
    private Set<String> provided(Path product) throws MojoExecutionException {
        EngineArtifacts engine = resolveEngine(product);
        try {
            Set<String> names = new TreeSet<>(EngineModules.providedModules(engine.majestikJar()));
            if (additionalProvidedModules != null) {
                names.addAll(additionalProvidedModules);
            }
            return names;
        } catch (IOException e) {
            throw new MojoExecutionException("cannot read provided modules from " + engine.majestikJar(), e);
        }
    }

    private EngineArtifacts resolveEngine(Path product) throws MojoExecutionException {
        Path work = workDirectory == null ? product.resolve("target").resolve("magik-generate")
                : workDirectory.toPath().toAbsolutePath().normalize();
        try {
            return new EngineResolver(repositorySystem, repositorySession, remoteRepositories())
                    .resolve(PluginDefaults.requireEngineVersion(engineVersion), work);
        } catch (EngineResolutionException e) {
            throw new MojoExecutionException(e.getMessage(), e);
        }
    }

    /** Remote repositories from the session, since no project supplies them. */
    private List<RemoteRepository> remoteRepositories() {
        if (session == null || session.getProjectBuildingRequest() == null) {
            return List.of();
        }
        return List.copyOf(RepositoryUtils.toRepos(session.getProjectBuildingRequest().getRemoteRepositories()));
    }

    private void writePom(Path pom, String what, String text) throws MojoExecutionException {
        if (Files.exists(pom) && !overwrite) {
            getLog().info("kept existing " + pom);
            return;
        }
        try {
            Files.createDirectories(pom.getParent());
            Files.writeString(pom, text, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new MojoExecutionException("cannot write " + pom, e);
        }
        getLog().info("wrote " + what + " " + pom);
    }

    private String pluginGroupId() {
        return pluginDescriptor != null ? pluginDescriptor.getGroupId() : "com.keronic.majestik";
    }

    private String pluginArtifactId() {
        return pluginDescriptor != null ? pluginDescriptor.getArtifactId() : "magik-maven-plugin";
    }

    private String pluginVersion() throws MojoExecutionException {
        String v = pluginDescriptor != null ? pluginDescriptor.getVersion() : PluginDefaults.pluginVersion();
        if (v == null) {
            throw new MojoExecutionException("cannot tell this plugin's version");
        }
        return v;
    }
}
