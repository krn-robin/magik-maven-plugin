package com.keronic.majestik.maven.engine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.keronic.majestik.maven.engine.RuntimeAssembler.JarEntry;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RuntimeAssemblerTest {

    @TempDir
    Path tmp;

    private Path file(String name, String content) throws IOException {
        Path p = tmp.resolve("src").resolve(name);
        Files.createDirectories(p.getParent());
        Files.writeString(p, content, StandardCharsets.UTF_8);
        return p;
    }

    @Test
    void copiesEngineModulesAndLibsAndWritesExecutableRunScript() throws IOException {
        Path engine = file("majestik.jar", "engine");
        Path bar = file("bar-1.0.jar", "bar");
        Path guava = file("guava-33.jar", "guava");
        Path out = tmp.resolve("out");

        String command = RuntimeAssembler.assemble(out, engine,
                List.of(new JarEntry("bar.jar", bar)), List.of(new JarEntry("guava-33.jar", guava)));

        assertEquals("engine", Files.readString(out.resolve("majestik.jar")));
        assertEquals("bar", Files.readString(out.resolve("bar.jar")));
        assertEquals("guava", Files.readString(out.resolve("lib/guava-33.jar")));
        assertFalse(Files.exists(out.resolve("bar-1.0.jar")));

        Path script = out.resolve("run.sh");
        String text = Files.readString(script);
        assertTrue(text.startsWith("#!/bin/sh\n"), text);
        assertTrue(text.contains("if [ -n \"$JAVA_HOME\" ]; then\n  JAVA=\"$JAVA_HOME/bin/java\"\nelse\n  JAVA=java\nfi\n"),
                text);
        assertTrue(text.contains("exec \"$JAVA\" -cp \"$DIR/majestik.jar:$DIR/bar.jar:$DIR/lib/guava-33.jar\""
                + " com.keronic.majestik.runtime.Main \"$@\"\n"), text);
        assertTrue(Files.getPosixFilePermissions(script).contains(PosixFilePermission.OWNER_EXECUTE));
        assertEquals("java -cp \"$DIR/majestik.jar:$DIR/bar.jar:$DIR/lib/guava-33.jar\""
                + " com.keronic.majestik.runtime.Main \"$@\"", command);
    }

    @Test
    void omitsLibDirWhenNoPlainJars() throws IOException {
        Path out = tmp.resolve("out");
        RuntimeAssembler.assemble(out, file("majestik.jar", "e"), List.of(), List.of());
        assertFalse(Files.exists(out.resolve("lib")));
        assertTrue(Files.isRegularFile(out.resolve("run.sh")));
    }

    @Test
    void recreatesDirectoryAndRemovesStaleFiles() throws IOException {
        Path out = tmp.resolve("out");
        Files.createDirectories(out.resolve("old/deep"));
        Files.writeString(out.resolve("old/deep/stale.jar"), "stale");
        Files.writeString(out.resolve("stale.jar"), "stale");

        RuntimeAssembler.assemble(out, file("majestik.jar", "e"), List.of(), List.of());

        assertFalse(Files.exists(out.resolve("old")));
        assertFalse(Files.exists(out.resolve("stale.jar")));
        assertTrue(Files.isRegularFile(out.resolve("majestik.jar")));
    }

    @Test
    void failsOnDuplicateModuleFileName() throws IOException {
        Path a = file("a/bar.jar", "a");
        Path b = file("b/bar.jar", "b");
        Path out = tmp.resolve("out");
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> RuntimeAssembler.assemble(
                out, file("majestik.jar", "e"), List.of(new JarEntry("bar.jar", a), new JarEntry("bar.jar", b)),
                List.of()));
        assertTrue(e.getMessage().contains("bar.jar"), e.getMessage());
    }

    @Test
    void failsWhenLibCollidesWithModule() throws IOException {
        Path a = file("a/x.jar", "a");
        Path b = file("b/x.jar", "b");
        assertThrows(IllegalArgumentException.class, () -> RuntimeAssembler.assemble(tmp.resolve("out"),
                file("majestik.jar", "e"), List.of(new JarEntry("x.jar", a)), List.of(new JarEntry("x.jar", b))));
    }

    @Test
    void rejectsFileNameWithSeparator() {
        assertThrows(IllegalArgumentException.class, () -> new JarEntry("lib/x.jar", tmp));
    }
}
