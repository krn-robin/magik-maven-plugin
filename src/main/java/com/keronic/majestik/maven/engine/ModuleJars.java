package com.keronic.majestik.maven.engine;

import java.io.IOException;
import java.nio.file.Path;
import java.util.jar.JarFile;
import java.util.jar.Manifest;

/**
 * Names of engine-written module jars. The engine writes {@code Bundle-Name} into each module jar's manifest
 * with the jar base name (the name the engine's {@code load_module} looks for as {@code <name>.jar}).
 */
public final class ModuleJars {

    static final String BUNDLE_NAME = "Bundle-Name";

    private ModuleJars() {}

    /**
     * Where the engine wrote the output jar of a module with jar base {@code jarBase} in {@code libs}. Engines differ:
     * the pinned one writes {@code <base>.jar}, a newer one writes {@code <base>-1.jar} (its default). Answers the
     * first that exists, else {@code <base>.jar}, so a missing jar is reported under that name.
     */
    public static Path resolveOutput(Path libs, String jarBase) {
        Path plain = libs.resolve(jarBase + ".jar");
        if (java.nio.file.Files.isRegularFile(plain)) {
            return plain;
        }
        Path suffixed = libs.resolve(jarBase + "-1.jar");
        return java.nio.file.Files.isRegularFile(suffixed) ? suffixed : plain;
    }

    /**
     * The file name a module jar must have in a runtime directory: {@code <Bundle-Name>.jar}.
     *
     * @throws IllegalArgumentException when the jar has no manifest, no {@code Bundle-Name}, or an unusable one
     * @throws IOException when the jar cannot be read
     */
    public static String jarFileName(Path jar) throws IOException {
        return moduleName(jar) + ".jar";
    }

    /**
     * The module name of a module jar, i.e. its {@code Bundle-Name}. This is the name {@code load_module} takes.
     *
     * @throws IllegalArgumentException when the jar has no manifest, no {@code Bundle-Name}, or an unusable one
     * @throws IOException when the jar cannot be read
     */
    public static String moduleName(Path jar) throws IOException {
        String name;
        try (JarFile jf = new JarFile(jar.toFile())) {
            Manifest mf = jf.getManifest();
            if (mf == null) {
                throw new IllegalArgumentException(jar.getFileName() + " has no META-INF/MANIFEST.MF; "
                        + "cannot determine its module name");
            }
            name = mf.getMainAttributes().getValue(BUNDLE_NAME);
        }
        if (name == null) {
            throw new IllegalArgumentException(jar.getFileName() + " has no " + BUNDLE_NAME
                    + " in its manifest; cannot determine its module name (is it an engine-written module jar?)");
        }
        name = name.strip();
        if (name.isEmpty() || name.indexOf('/') >= 0 || name.indexOf('\\') >= 0 || name.equals(".")
                || name.equals("..")) {
            throw new IllegalArgumentException(jar.getFileName() + " has an unusable " + BUNDLE_NAME + " '" + name + "'");
        }
        return name;
    }
}
