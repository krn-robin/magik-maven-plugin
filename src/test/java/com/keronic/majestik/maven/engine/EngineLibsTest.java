package com.keronic.majestik.maven.engine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.keronic.majestik.maven.engine.RuntimeAssembler.JarEntry;

class EngineLibsTest {

    @TempDir
    Path tmp;

    private Path engine;
    private Path bar;
    private Path baz;

    @BeforeEach
    void setUp() throws IOException {
        engine = Files.writeString(tmp.resolve("majestik.jar"), "engine");
        bar = Files.writeString(tmp.resolve("repo-bar.jar"), "bar");
        baz = Files.writeString(tmp.resolve("repo-baz.jar"), "baz");
    }

    @Test
    void copiesEngineAndDependenciesBesideEachOtherAndPutsThemOnTheClasspath() throws IOException {
        Path dir = tmp.resolve("engine-libs");
        List<Path> cp = EngineLibs.stage(dir, engine,
                List.of(new JarEntry("bar.jar", bar), new JarEntry("baz.jar", baz)));

        assertEquals(List.of(dir.resolve("majestik.jar"), dir.resolve("bar.jar"), dir.resolve("baz.jar")), cp);
        assertEquals("engine", Files.readString(dir.resolve("majestik.jar")));
        assertEquals("bar", Files.readString(dir.resolve("bar.jar")));
        assertEquals("baz", Files.readString(dir.resolve("baz.jar")));
    }

    @Test
    void copiesKeepTheSourceMtimeSoTheAppCdsArchiveStaysValid() throws IOException {
        java.nio.file.attribute.FileTime old = java.nio.file.attribute.FileTime.fromMillis(1_700_000_000_000L);
        Files.setLastModifiedTime(engine, old);
        Files.setLastModifiedTime(bar, old);
        Path dir = tmp.resolve("engine-libs");
        EngineLibs.stage(dir, engine, List.of(new JarEntry("bar.jar", bar)));
        assertEquals(old, Files.getLastModifiedTime(dir.resolve("majestik.jar")));
        assertEquals(old, Files.getLastModifiedTime(dir.resolve("bar.jar")));
    }

    @Test
    void onlyTheEngineWhenThereAreNoDependencies() throws IOException {
        Path dir = tmp.resolve("engine-libs");
        assertEquals(List.of(dir.resolve("majestik.jar")), EngineLibs.stage(dir, engine, List.of()));
    }

    @Test
    void recreatesTheDirectory() throws IOException {
        Path dir = tmp.resolve("engine-libs");
        EngineLibs.stage(dir, engine, List.of(new JarEntry("bar.jar", bar)));
        Files.writeString(dir.resolve("stale.jar"), "old");

        EngineLibs.stage(dir, engine, List.of());

        assertFalse(Files.exists(dir.resolve("stale.jar")));
        assertFalse(Files.exists(dir.resolve("bar.jar")));
        assertTrue(Files.isRegularFile(dir.resolve("majestik.jar")));
    }

    @Test
    void rejectsDuplicateFileNames() {
        Path dir = tmp.resolve("engine-libs");
        assertThrows(IllegalArgumentException.class, () -> EngineLibs.stage(dir, engine,
                List.of(new JarEntry("bar.jar", bar), new JarEntry("bar.jar", baz))));
        assertThrows(IllegalArgumentException.class, () -> EngineLibs.stage(dir, engine,
                List.of(new JarEntry("majestik.jar", bar))));
    }
}
