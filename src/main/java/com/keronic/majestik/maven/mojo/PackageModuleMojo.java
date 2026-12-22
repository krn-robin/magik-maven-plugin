package com.keronic.majestik.maven.mojo;

import com.keronic.majestik.maven.engine.ModuleJars;
import static java.nio.file.StandardCopyOption.REPLACE_EXISTING;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugins.annotations.LifecyclePhase;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;
import org.apache.maven.project.MavenProject;

import com.keronic.majestik.maven.moduledef.ModuleDef;

/** Sets the engine-written module jar as the project's main artifact (docs/decisions/0006). */
@Mojo(name = "package-module", defaultPhase = LifecyclePhase.PACKAGE, threadSafe = true)
public class PackageModuleMojo extends AbstractMojo {

    @Parameter(defaultValue = "${project}", readonly = true, required = true)
    private MavenProject project;

    /** Directory holding module.def; used only to locate the jar when magik:compile did not run in this build. */
    @Parameter(property = "magik.moduleDirectory", defaultValue = "${project.basedir}", required = true)
    private File moduleDirectory;

    @Override
    public void execute() throws MojoExecutionException {
        Path source = locateModuleJar();
        if (!Files.isRegularFile(source)) {
            throw new MojoExecutionException("Module jar not found at " + source
                    + " -- run magik:compile first (it runs before package-module in the lifecycle)");
        }
        Path target = Path.of(project.getBuild().getDirectory(), project.getBuild().getFinalName() + ".jar");
        try {
            Files.createDirectories(target.toAbsolutePath().getParent());
            Files.copy(source, target, REPLACE_EXISTING);
        } catch (IOException e) {
            throw new MojoExecutionException("Cannot copy " + source + " to " + target, e);
        }
        project.getArtifact().setFile(target.toFile());
        getLog().info("Packaged module jar " + target);
    }

    private Path locateModuleJar() throws MojoExecutionException {
        Object fromCompile = project.getContextValue(CompileMojo.MODULE_JAR_CONTEXT_KEY);
        if (fromCompile instanceof String path && !path.isBlank()) {
            return Path.of(path);
        }
        try {
            ModuleDef def = ModuleDef.read(moduleDirectory.toPath().resolve("module.def"));
            return ModuleJars.resolveOutput(Path.of(project.getBuild().getDirectory(), "magik", "libs"), def.jarBase());
        } catch (IOException | IllegalArgumentException e) {
            throw new MojoExecutionException("Cannot read module.def in " + moduleDirectory, e);
        }
    }
}
