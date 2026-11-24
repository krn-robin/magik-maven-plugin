package com.keronic.majestik.maven.engine;

import static java.nio.charset.StandardCharsets.UTF_8;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.stream.Stream;

/**
 * Opt-in fast start of the engine JVM ({@code magik.fastStart}, docs/reports/2026-11-24-fork-overhead-spike.md).
 *
 * <p>When enabled the fork gets C1 only and SerialGC (the spike's measured flags) plus an AppCDS archive of the
 * classpath, written by JDK 19+ {@code -XX:+AutoCreateSharedArchive}. The archive is per project, under
 * {@code <workDir>/cds/}. Its name carries the engine version, the SHA-256 of {@code majestik.jar}, the JDK version
 * and a digest of the whole classpath (each jar's name, size, mtime and content). The JVM validates an archive by
 * jar name, size and mtime, and it does <em>not</em> rewrite a mismatched archive (checked on JDK 25), so a changed
 * classpath must get a new name; otherwise the archive would stay rejected forever. Archives with other names in
 * {@code cds/} are deleted when a new one is chosen.
 *
 * <p>Fast start does not change the compiled output (checked by the {@code fast-start} IT), so it is not part of the
 * build stamp: toggling it does not force a rebuild.
 */
public final class FastStart {

    /** First JDK whose {@code -XX:+AutoCreateSharedArchive} is available. */
    static final int CDS_AUTO_ARCHIVE_MIN_JAVA = 19;

    private static final String ARCHIVE_DIR = "cds";
    private static final String ARCHIVE_SUFFIX = ".jsa";

    private FastStart() {}

    /**
     * The JVM arguments for the fork: {@code userArgs} followed by the fast-start arguments when {@code enabled}.
     * Without the flag the result is {@code userArgs} unchanged and nothing is written.
     *
     * @param userArgs      the {@code magik.jvmArgs} setting; must not already select a GC, the JIT tier or CDS
     * @param java          the {@code java} executable the fork will run
     * @param workDir       the magik working directory; the archive goes under {@code cds/} there
     * @param engineVersion the engine release, part of the archive name
     * @param classpath    the fork's classpath as {@link EngineLibs#stage} returns it: {@code majestik.jar} first
     * @param log           receives one line describing what was enabled, or why CDS was skipped
     * @throws IllegalArgumentException when {@code userArgs} conflicts with a fast-start flag
     */
    public static List<String> withFastStart(boolean enabled, List<String> userArgs, Path java, Path workDir,
            String engineVersion, List<Path> classpath, Consumer<String> log) throws IOException {
        if (!enabled) {
            return userArgs;
        }
        for (String arg : userArgs) {
            if (conflicts(arg)) {
                throw new IllegalArgumentException("magik.fastStart=true cannot be combined with magik.jvmArgs '"
                        + arg + "': fast start sets the GC, the JIT tier and the CDS archive itself");
            }
        }
        List<String> out = new ArrayList<>(userArgs);
        out.addAll(List.of("-XX:TieredStopAtLevel=1", "-XX:+UseSerialGC"));

        String javaVersion = javaVersion(java).orElse("unknown");
        Optional<Integer> major = major(javaVersion);
        if (major.isPresent() && major.get() >= CDS_AUTO_ARCHIVE_MIN_JAVA) {
            Path majestik = classpath.get(0);
            Path archive = archiveFile(workDir, engineVersion, sha256Prefix(majestik, 16), javaVersion,
                    classpathKey(classpath));
            Files.createDirectories(archive.getParent());
            pruneOtherArchives(archive);
            out.addAll(cdsArgs(archive));
            log.accept("Engine fast start: C1 + SerialGC, AppCDS archive " + archive);
        } else {
            log.accept("Engine fast start: C1 + SerialGC; AppCDS needs JDK " + CDS_AUTO_ARCHIVE_MIN_JAVA
                    + "+ and the engine java is " + javaVersion + ", so no archive is used");
        }
        return out;
    }

    /** {@code -XX:SharedArchiveFile=<archive> -XX:+AutoCreateSharedArchive}, and {@code -Xlog:cds=error}. */
    static List<String> cdsArgs(Path archive) {
        // -Xlog:cds=error: the JDK prints dump-time "JFR event class" warnings into the build log on every write
        // of the archive. A rejected archive still shows, as an "[error][cds] shared class paths mismatch" line.
        return List.of("-XX:SharedArchiveFile=" + archive, "-XX:+AutoCreateSharedArchive", "-Xlog:cds=error");
    }

    /**
     * {@code <workDir>/cds/<engineVersion>-<majestikSha16>-<javaVersion>-<classpathKey>.jsa}. Characters outside
     * {@code [A-Za-z0-9._-]} in the parts become {@code _}.
     */
    public static Path archiveFile(Path workDir, String engineVersion, String majestikSha16, String javaVersion,
            String classpathKey) {
        return workDir.resolve(ARCHIVE_DIR).resolve(archiveName(engineVersion, majestikSha16, javaVersion,
                classpathKey));
    }

    static String archiveName(String engineVersion, String majestikSha16, String javaVersion, String classpathKey) {
        return sanitize(engineVersion) + "-" + sanitize(majestikSha16) + "-" + sanitize(javaVersion) + "-"
                + sanitize(classpathKey) + ARCHIVE_SUFFIX;
    }

    /**
     * A 16-hex digest over each classpath entry's file name, size, mtime (millis) and SHA-256 content, in order.
     * Any change the JVM would reject as a mismatch changes this key.
     */
    public static String classpathKey(List<Path> classpath) throws IOException {
        StringBuilder text = new StringBuilder();
        for (Path p : classpath) {
            text.append(p.getFileName()).append(' ').append(Files.size(p)).append(' ')
                    .append(Files.getLastModifiedTime(p).toMillis()).append(' ')
                    .append(sha256Prefix(p, 64)).append('\n');
        }
        return sha256Text(text.toString()).substring(0, 16);
    }

    /**
     * The {@code JAVA_VERSION} of the JDK that {@code java} belongs to, read from the {@code release} file beside
     * its {@code bin} directory. Empty when there is no such file (a JRE without it, or a wrapper script).
     */
    public static Optional<String> javaVersion(Path java) throws IOException {
        Path home = java.toAbsolutePath().normalize().getParent();
        if (home == null || home.getParent() == null) {
            return Optional.empty();
        }
        Path release = home.getParent().resolve("release");
        if (!Files.isRegularFile(release)) {
            return Optional.empty();
        }
        for (String line : Files.readAllLines(release)) {
            if (line.startsWith("JAVA_VERSION=")) {
                String v = line.substring("JAVA_VERSION=".length()).strip();
                if (v.length() >= 2 && v.startsWith("\"") && v.endsWith("\"")) {
                    v = v.substring(1, v.length() - 1);
                }
                return v.isBlank() ? Optional.empty() : Optional.of(v);
            }
        }
        return Optional.empty();
    }

    /** The feature number of a Java version string such as {@code 25.0.5} or {@code 1.8.0_402}; empty if unknown. */
    static Optional<Integer> major(String version) {
        String[] parts = version.split("[.+_\\-]");
        try {
            int first = Integer.parseInt(parts[0]);
            if (first == 1 && parts.length > 1) {
                return Optional.of(Integer.parseInt(parts[1]));
            }
            return Optional.of(first);
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }

    /** The first {@code hexChars} hex digits of the SHA-256 of {@code file}. */
    public static String sha256Prefix(Path file, int hexChars) throws IOException {
        return sha256Bytes(Files.readAllBytes(file)).substring(0, hexChars);
    }

    private static void pruneOtherArchives(Path keep) throws IOException {
        try (Stream<Path> files = Files.list(keep.getParent())) {
            for (Path f : files.toList()) {
                if (f.getFileName().toString().endsWith(ARCHIVE_SUFFIX) && !f.equals(keep)) {
                    Files.deleteIfExists(f);
                }
            }
        }
    }

    private static boolean conflicts(String arg) {
        return arg.startsWith("-XX:TieredStopAtLevel")
                || arg.startsWith("-XX:SharedArchiveFile")
                || arg.startsWith("-XX:ArchiveClassesAtExit")
                || arg.equals("-XX:+AutoCreateSharedArchive")
                || (arg.startsWith("-XX:+Use") && arg.endsWith("GC"))
                || (arg.startsWith("-XX:-Use") && arg.endsWith("GC"));
    }

    private static String sanitize(String s) {
        return s.replaceAll("[^A-Za-z0-9._-]", "_");
    }

    private static String sha256Text(String text) {
        return sha256Bytes(text.getBytes(UTF_8));
    }

    private static String sha256Bytes(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }
}
