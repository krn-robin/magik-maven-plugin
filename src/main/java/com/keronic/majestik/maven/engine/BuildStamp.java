package com.keronic.majestik.maven.engine;

import static java.nio.charset.StandardCharsets.UTF_8;

import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.SortedMap;
import java.util.TreeMap;

import com.keronic.majestik.maven.engine.RuntimeAssembler.JarEntry;

/**
 * Fingerprint of everything that determines a compile's output, stored as {@code <workDir>/build.stamp}.
 * A matching stamp plus an existing module jar lets {@code magik:compile} skip the engine fork.
 *
 * <p>Inputs: the files the stager would copy (same exclusion rules as {@link CompRootStager#isExcluded}), the
 * {@code product.def} that is staged with them, the engine builder, the dependency module jars, and the caller's settings (engine version,
 * plugin version, product, group, JVM arguments, ...). Paths are relative, content is hashed, and everything is
 * sorted, so the result does not depend on the file system walk order.
 */
public final class BuildStamp {

    public static final String FILE_NAME = "build.stamp";

    private BuildStamp() {}

    /**
     * Returns the hex SHA-256 over the inputs.
     *
     * @param moduleDir  the module directory that is staged
     * @param workDir    the magik working directory; never fingerprinted (it holds generated output)
     * @param builder    the {@code generic_builder.magik} that the engine runs
     * @param productDef the {@code product.def} copied into comp_root, if any
     * @param settings   other inputs by name, e.g. {@code engine}, {@code plugin}, {@code product}, {@code jvmArgs}
     */
    public static String compute(Path moduleDir, Path workDir, Path builder, Optional<Path> productDef,
            SortedMap<String, String> settings) throws IOException {
        return compute(moduleDir, workDir, builder, productDef, settings, List.of());
    }

    /**
     * As {@link #compute(Path, Path, Path, Optional, SortedMap)}, also fingerprinting the dependency module jars that
     * are copied next to the engine for the build: each one's file name and content, so a changed dependency
     * triggers a rebuild.
     *
     * @param dependencyJars the module jars the build loads, with the name each gets in the engine directory
     */
    public static String compute(Path moduleDir, Path workDir, Path builder, Optional<Path> productDef,
            SortedMap<String, String> settings, List<JarEntry> dependencyJars) throws IOException {
        Path src = moduleDir.toAbsolutePath().normalize();
        Path work = workDir.toAbsolutePath().normalize();
        SortedMap<String, String> files = new TreeMap<>();
        Files.walkFileTree(src, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
                if (dir.equals(src)) {
                    return FileVisitResult.CONTINUE;
                }
                if (dir.equals(work) || CompRootStager.isExcluded(src, dir, true)) {
                    return FileVisitResult.SKIP_SUBTREE;
                }
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                if (!CompRootStager.isExcluded(src, file, false)) {
                    String rel = src.relativize(file).toString().replace('\\', '/');
                    files.put(rel, sha256(Files.readAllBytes(file)));
                }
                return FileVisitResult.CONTINUE;
            }
        });

        StringBuilder text = new StringBuilder();
        for (Map.Entry<String, String> e : settings.entrySet()) {
            text.append("setting ").append(e.getKey()).append(' ').append(e.getValue()).append('\n');
        }
        text.append("builder ").append(sha256(Files.readAllBytes(builder))).append('\n');
        if (productDef.isPresent()) {
            text.append("product.def ").append(sha256(Files.readAllBytes(productDef.get()))).append('\n');
        }
        List<JarEntry> deps = new ArrayList<>(dependencyJars);
        deps.sort(Comparator.comparing(JarEntry::fileName));
        for (JarEntry dep : deps) {
            text.append("dependency ").append(dep.fileName()).append(' ')
                    .append(sha256(Files.readAllBytes(dep.source()))).append('\n');
        }
        for (Map.Entry<String, String> e : files.entrySet()) {
            text.append("file ").append(e.getKey()).append(' ').append(e.getValue()).append('\n');
        }
        return sha256(text.toString().getBytes(UTF_8));
    }

    /** The stamp stored in {@code workDir}, if any. */
    public static Optional<String> read(Path workDir) throws IOException {
        Path file = workDir.resolve(FILE_NAME);
        if (!Files.isRegularFile(file)) {
            return Optional.empty();
        }
        return Optional.of(Files.readString(file, UTF_8).strip());
    }

    /** Writes {@code stamp} into {@code workDir}, creating the directory if needed. */
    public static void write(Path workDir, String stamp) throws IOException {
        Files.createDirectories(workDir);
        Files.writeString(workDir.resolve(FILE_NAME), stamp + "\n", UTF_8);
    }

    /** Removes the stamp from {@code workDir}, so that a build which then fails cannot leave a valid stamp. */
    public static void delete(Path workDir) throws IOException {
        Files.deleteIfExists(workDir.resolve(FILE_NAME));
    }

    private static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }
}
