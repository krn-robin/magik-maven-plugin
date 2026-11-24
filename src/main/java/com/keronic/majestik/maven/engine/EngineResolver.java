package com.keronic.majestik.maven.engine;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import org.eclipse.aether.RepositorySystem;
import org.eclipse.aether.RepositorySystemSession;
import org.eclipse.aether.artifact.Artifact;
import org.eclipse.aether.artifact.DefaultArtifact;
import org.eclipse.aether.resolution.ArtifactRequest;
import org.eclipse.aether.resolution.ArtifactResolutionException;
import org.eclipse.aether.resolution.ArtifactResult;
import org.eclipse.aether.repository.RemoteRepository;

/**
 * Resolves an engine release ({@code majestik.jar} and its matching builder zip) through Maven Resolver.
 * See docs/decisions/0005-engine-as-maven-artifact.md.
 */
public final class EngineResolver {

    static final String GROUP_ID = "com.keronic.majestik";
    static final String ARTIFACT_ID = "majestik";
    static final String BUILDER_CLASSIFIER = "builder";
    static final String BUILDER_ENTRY = "generic_builder.magik";
    static final String CHECKSUM_ENTRY = "ENGINE.sha256";
    static final String JAR_NAME = "majestik.jar";

    private final RepositorySystem system;
    private final RepositorySystemSession session;
    private final List<RemoteRepository> repos;

    public EngineResolver(RepositorySystem system, RepositorySystemSession session, List<RemoteRepository> repos) {
        this.system = system;
        this.session = session;
        this.repos = List.copyOf(repos);
    }

    /**
     * Resolves the engine {@code version} and extracts its builder into {@code workDir/engine/<version>/}.
     * The builder is re-extracted only when it is missing or older than the zip.
     */
    public EngineArtifacts resolve(String version, Path workDir) throws EngineResolutionException {
        return resolve(version, workDir, false);
    }

    /**
     * As {@link #resolve(String, Path)}; with {@code withMunit} also resolves the release's munit jar
     * ({@code com.keronic.majestik:munit:<version>}, installed by scripts/install-engine-release.sh).
     */
    public EngineArtifacts resolve(String version, Path workDir, boolean withMunit) throws EngineResolutionException {
        Artifact jar = new DefaultArtifact(GROUP_ID, ARTIFACT_ID, "", "jar", version);
        Artifact zip = new DefaultArtifact(GROUP_ID, ARTIFACT_ID, BUILDER_CLASSIFIER, "zip", version);
        Path jarFile = resolveFile(jar, version);
        Path zipFile = resolveFile(zip, version);
        Path munitFile = withMunit
                ? resolveFile(new DefaultArtifact(GROUP_ID, MunitRelease.ARTIFACT_ID, "", "jar", version), version)
                : null;

        Path destDir = workDir.resolve("engine").resolve(version);
        Path builder = destDir.resolve(BUILDER_ENTRY);
        try {
            Files.createDirectories(destDir);
            if (!isUpToDate(builder, zipFile)) {
                extractBuilder(zipFile, destDir);
            }
            Path sha = destDir.resolve(CHECKSUM_ENTRY);
            if (hasEntry(zipFile, CHECKSUM_ENTRY)) {
                extractEntry(zipFile, CHECKSUM_ENTRY, destDir);
                Map<String, Path> files = new HashMap<>();
                files.put(JAR_NAME, jarFile);
                files.put(BUILDER_ENTRY, builder);
                verifyChecksums(sha, files);
            }
        } catch (IOException e) {
            throw new EngineResolutionException("cannot extract engine " + version + " builder: " + e.getMessage(), e);
        }
        return new EngineArtifacts(version, jarFile, builder, munitFile);
    }

    private Path resolveFile(Artifact artifact, String version) throws EngineResolutionException {
        try {
            ArtifactResult result = system.resolveArtifact(session, new ArtifactRequest(artifact, repos, null));
            return result.getArtifact().getFile().toPath();
        } catch (ArtifactResolutionException e) {
            throw new EngineResolutionException("cannot resolve engine " + version + " (" + artifact
                    + "). If it is not published, install a release directory with: "
                    + "scripts/install-engine-release.sh <release-dir> " + version, e);
        }
    }

    static boolean isUpToDate(Path target, Path source) throws IOException {
        return Files.isRegularFile(target)
                && Files.getLastModifiedTime(target).compareTo(Files.getLastModifiedTime(source)) >= 0;
    }

    /** Extracts {@code generic_builder.magik} from the builder zip into {@code destDir}. */
    static Path extractBuilder(Path builderZip, Path destDir) throws IOException {
        return extractEntry(builderZip, BUILDER_ENTRY, destDir);
    }

    private static Path extractEntry(Path zipFile, String name, Path destDir) throws IOException {
        try (ZipFile zip = new ZipFile(zipFile.toFile())) {
            ZipEntry entry = zip.getEntry(name);
            if (entry == null) {
                throw new IOException("entry " + name + " not found in " + zipFile.getFileName());
            }
            Files.createDirectories(destDir);
            Path out = destDir.resolve(name);
            try (InputStream in = zip.getInputStream(entry); OutputStream os = Files.newOutputStream(out)) {
                in.transferTo(os);
            }
            return out;
        }
    }

    private static boolean hasEntry(Path zipFile, String name) throws IOException {
        try (ZipFile zip = new ZipFile(zipFile.toFile())) {
            return zip.getEntry(name) != null;
        }
    }

    /**
     * Checks each file named in {@code sha256File} (sha256sum format: {@code <hex>  <name>}) whose name is a key
     * of {@code filesByName}. Names not in the map are ignored.
     */
    static void verifyChecksums(Path sha256File, Map<String, Path> filesByName) throws EngineResolutionException {
        List<String> lines;
        try {
            lines = Files.readAllLines(sha256File);
        } catch (IOException e) {
            throw new EngineResolutionException("cannot read " + sha256File, e);
        }
        for (String line : lines) {
            String trimmed = line.strip();
            if (trimmed.isEmpty()) {
                continue;
            }
            int sep = trimmed.indexOf(' ');
            if (sep < 0) {
                throw new EngineResolutionException("malformed line in " + sha256File.getFileName() + ": " + line);
            }
            String expected = trimmed.substring(0, sep).toLowerCase(Locale.ROOT);
            String name = trimmed.substring(sep + 1).strip();
            if (name.startsWith("*")) {
                name = name.substring(1);
            }
            Path file = filesByName.get(name);
            if (file == null) {
                continue;
            }
            String actual;
            try {
                actual = sha256Hex(file);
            } catch (IOException e) {
                throw new EngineResolutionException("cannot read " + file + " for checksum", e);
            }
            if (!actual.equals(expected)) {
                throw new EngineResolutionException("sha256 mismatch for " + name + ": expected " + expected
                        + ", got " + actual + " (" + file + ")");
            }
        }
    }

    private static String sha256Hex(Path file) throws IOException {
        MessageDigest md;
        try {
            md = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
        try (InputStream in = new DigestInputStream(Files.newInputStream(file), md)) {
            in.transferTo(OutputStream.nullOutputStream());
        }
        return HexFormat.of().formatHex(md.digest());
    }
}
