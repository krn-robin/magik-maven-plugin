package com.keronic.majestik.maven.engine;

import static java.nio.file.StandardCopyOption.COPY_ATTRIBUTES;
import static java.nio.file.StandardCopyOption.REPLACE_EXISTING;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.keronic.majestik.maven.engine.RuntimeAssembler.JarEntry;

/**
 * Lays out the directory the engine JVM runs from when a module has dependency modules. It holds a copy of
 * {@code majestik.jar} and each dependency module jar, side by side: {@code load_module} only finds jars beside
 * {@code majestik.jar}, and the same jars go on the forked JVM's classpath so that boot registers them (see
 * docs/reports/2026-11-21-compile-time-dependency-spike.md, case fixcp).
 */
public final class EngineLibs {

    private EngineLibs() {}

    /**
     * Recreates {@code dir} with a copy of {@code engineJar} and the dependency jars, and returns the classpath
     * for the forked JVM: the copy of {@code majestik.jar} first, then the dependency jars in the order given.
     *
     * @throws IllegalArgumentException when two jars would get the same file name
     */
    public static List<Path> stage(Path dir, Path engineJar, List<JarEntry> dependencies) throws IOException {
        Path out = dir.toAbsolutePath().normalize();
        Set<String> names = new HashSet<>();
        names.add(RuntimeAssembler.ENGINE_JAR);
        for (JarEntry dep : dependencies) {
            RuntimeAssembler.claim(names, dep.fileName(), dep.source());
        }

        RuntimeAssembler.deleteRecursively(out);
        Files.createDirectories(out);
        List<Path> classpath = new ArrayList<>();
        // COPY_ATTRIBUTES keeps each copy's mtime equal to its source: the AppCDS archive of the fast start
        // (FastStart) is rejected when a classpath jar's mtime changes, so every build would otherwise rewrite it.
        Path engine = out.resolve(RuntimeAssembler.ENGINE_JAR);
        Files.copy(engineJar, engine, REPLACE_EXISTING, COPY_ATTRIBUTES);
        classpath.add(engine);
        for (JarEntry dep : dependencies) {
            Path target = out.resolve(dep.fileName());
            Files.copy(dep.source(), target, REPLACE_EXISTING, COPY_ATTRIBUTES);
            classpath.add(target);
        }
        return classpath;
    }
}
