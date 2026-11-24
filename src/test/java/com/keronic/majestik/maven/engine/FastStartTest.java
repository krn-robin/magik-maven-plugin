package com.keronic.majestik.maven.engine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class FastStartTest {

    @TempDir
    Path tmp;

    /** A fake JDK: {@code <home>/bin/java} and {@code <home>/release} with the given JAVA_VERSION. */
    private Path fakeJdk(String name, String javaVersion) throws IOException {
        Path home = tmp.resolve(name);
        Files.createDirectories(home.resolve("bin"));
        Files.writeString(home.resolve("bin/java"), "");
        Files.writeString(home.resolve("release"), "IMPLEMENTOR=\"x\"\nJAVA_VERSION=\"" + javaVersion + "\"\n");
        return home.resolve("bin/java");
    }

    /** An engine-libs style classpath: majestik.jar first, then the dependency jars. */
    private List<Path> classpath(String majestikText, String... deps) throws IOException {
        List<Path> cp = new ArrayList<>();
        Path dir = tmp.resolve("engine-libs");
        Files.createDirectories(dir);
        cp.add(Files.writeString(dir.resolve("majestik.jar"), majestikText));
        for (String dep : deps) {
            cp.add(Files.writeString(dir.resolve(dep + ".jar"), dep));
        }
        return cp;
    }

    private static Consumer<String> none() {
        return line -> { throw new AssertionError("no log expected: " + line); };
    }

    @Test
    void disabledLeavesUserArgsUntouchedAndWritesNothing() throws IOException {
        List<String> user = List.of("-Xmx1g");
        List<String> out = FastStart.withFastStart(false, user, fakeJdk("jdk25", "25.0.5"), tmp.resolve("work"),
                "1.0", classpath("engine"), none());
        assertEquals(user, out);
        assertFalse(Files.exists(tmp.resolve("work")));
    }

    @Test
    void enabledAddsC1SerialGcAndAutoArchive() throws IOException {
        List<String> lines = new ArrayList<>();
        Path work = tmp.resolve("work");
        List<Path> cp = classpath("engine", "bar");
        List<String> out = FastStart.withFastStart(true, List.of("-Xmx1g"), fakeJdk("jdk25", "25.0.5"), work,
                "2026.11.18.3", cp, lines::add);

        Path archive = FastStart.archiveFile(work, "2026.11.18.3", FastStart.sha256Prefix(cp.get(0), 16), "25.0.5",
                FastStart.classpathKey(cp));
        assertEquals(List.of("-Xmx1g", "-XX:TieredStopAtLevel=1", "-XX:+UseSerialGC",
                "-XX:SharedArchiveFile=" + archive, "-XX:+AutoCreateSharedArchive", "-Xlog:cds=error"), out);
        assertTrue(Files.isDirectory(archive.getParent()), "cds directory is created before the fork");
        assertEquals(1, lines.size());
        assertTrue(lines.get(0).contains(archive.toString()), lines.get(0));
    }

    @Test
    void oldJdkGetsC1AndSerialGcButNoArchive() throws IOException {
        List<String> lines = new ArrayList<>();
        Path work = tmp.resolve("work");
        List<String> out = FastStart.withFastStart(true, List.of(), fakeJdk("jdk17", "17.0.9"), work,
                "1.0", classpath("engine"), lines::add);
        assertEquals(List.of("-XX:TieredStopAtLevel=1", "-XX:+UseSerialGC"), out);
        assertTrue(lines.get(0).contains("no archive is used"), lines.get(0));
        assertFalse(Files.exists(work.resolve("cds")));
    }

    @Test
    void unknownJavaVersionIsTreatedAsOldJdk() throws IOException {
        Path bare = tmp.resolve("bare/bin/java");
        Files.createDirectories(bare.getParent());
        Files.writeString(bare, "");
        List<String> out = FastStart.withFastStart(true, List.of(), bare, tmp.resolve("work"), "1.0",
                classpath("engine"), line -> { });
        assertEquals(List.of("-XX:TieredStopAtLevel=1", "-XX:+UseSerialGC"), out);
    }

    @Test
    void conflictingUserFlagsFailFast() throws IOException {
        Path java = fakeJdk("jdk25", "25.0.5");
        for (String bad : List.of("-XX:+UseG1GC", "-XX:+UseParallelGC", "-XX:-UseSerialGC", "-XX:TieredStopAtLevel=4",
                "-XX:SharedArchiveFile=/x.jsa", "-XX:ArchiveClassesAtExit=/x.jsa", "-XX:+AutoCreateSharedArchive")) {
            assertThrows(IllegalArgumentException.class, () -> FastStart.withFastStart(true, List.of(bad), java,
                    tmp.resolve("work"), "1.0", classpath("engine"), line -> { }), bad);
        }
    }

    @Test
    void conflictingFlagsAreIgnoredWhenDisabled() throws IOException {
        List<String> user = List.of("-XX:+UseG1GC");
        assertEquals(user, FastStart.withFastStart(false, user, fakeJdk("jdk25", "25.0.5"), tmp.resolve("w"),
                "1.0", classpath("engine"), line -> { }));
    }

    @Test
    void changedDependencyGetsANewArchiveName() throws IOException {
        List<Path> before = classpath("engine", "bar");
        String key = FastStart.classpathKey(before);
        // same content, new mtime: the JVM rejects that too, so the key must change
        Files.setLastModifiedTime(before.get(1), FileTime.fromMillis(1_700_000_000_000L));
        assertNotEquals(key, FastStart.classpathKey(before));
        // new content
        String mtimeKey = FastStart.classpathKey(before);
        Files.writeString(before.get(1), "changed");
        assertNotEquals(mtimeKey, FastStart.classpathKey(before));
    }

    @Test
    void staleArchivesInTheCdsDirectoryArePruned() throws IOException {
        Path work = tmp.resolve("work");
        Files.createDirectories(work.resolve("cds"));
        Path stale = Files.writeString(work.resolve("cds/old-archive.jsa"), "x");
        Path notAnArchive = Files.writeString(work.resolve("cds/keep.txt"), "x");
        List<Path> cp = classpath("engine");
        // the archive the JVM wrote for this classpath on an earlier build
        Path current = FastStart.archiveFile(work, "1.0", FastStart.sha256Prefix(cp.get(0), 16), "25.0.5",
                FastStart.classpathKey(cp));
        Files.writeString(current, "archive");

        FastStart.withFastStart(true, List.of(), fakeJdk("jdk25", "25.0.5"), work, "1.0", cp, line -> { });

        assertFalse(Files.exists(stale));
        assertTrue(Files.exists(notAnArchive));
        assertTrue(Files.exists(current));
    }

    @Test
    void archiveNameIsKeyedByEngineJarJavaAndClasspath() {
        Path work = tmp.resolve("work");
        assertEquals(work.resolve("cds").resolve("2026.11.18.3-0123456789abcdef-25.0.5-fedcba9876543210.jsa"),
                FastStart.archiveFile(work, "2026.11.18.3", "0123456789abcdef", "25.0.5", "fedcba9876543210"));
        assertEquals("1.0-aa-25.0.5_1-k.jsa", FastStart.archiveName("1.0", "aa", "25.0.5+1", "k"));
        assertEquals("a_b-c_d-d-e.jsa", FastStart.archiveName("a b", "c/d", "d", "e"));
    }

    @Test
    void sha256PrefixIsStableAndChangesWithContent() throws IOException {
        Path jar = Files.writeString(tmp.resolve("j.jar"), "engine");
        String first = FastStart.sha256Prefix(jar, 16);
        assertEquals(16, first.length());
        assertEquals(first, FastStart.sha256Prefix(jar, 16));
        Files.writeString(jar, "other");
        assertNotEquals(first, FastStart.sha256Prefix(jar, 16));
    }

    @Test
    void javaVersionReadsReleaseFileBesideBin() throws IOException {
        assertEquals(Optional.of("25.0.5"), FastStart.javaVersion(fakeJdk("jdk25", "25.0.5")));
        Path nothing = tmp.resolve("plain/bin/java");
        Files.createDirectories(nothing.getParent());
        assertEquals(Optional.empty(), FastStart.javaVersion(nothing));
    }

    @Test
    void majorVersionParsesBothSchemes() {
        assertEquals(Optional.of(25), FastStart.major("25.0.5"));
        assertEquals(Optional.of(19), FastStart.major("19"));
        assertEquals(Optional.of(8), FastStart.major("1.8.0_402"));
        assertEquals(Optional.empty(), FastStart.major("unknown"));
    }
}
