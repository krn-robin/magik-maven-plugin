package com.keronic.majestik.maven.engine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class EngineModulesTest {

    @TempDir
    Path tmp;

    private static Path jar(Path file, String... entries) throws IOException {
        try (OutputStream os = Files.newOutputStream(file); ZipOutputStream zos = new ZipOutputStream(os)) {
            for (int i = 0; i < entries.length; i += 2) {
                zos.putNextEntry(new ZipEntry(entries[i]));
                zos.write(entries[i + 1].getBytes(StandardCharsets.UTF_8));
                zos.closeEntry();
            }
        }
        return file;
    }

    @Test
    void readsFirstColumnSkippingBlankAndCommentLines() throws IOException {
        Path file = jar(tmp.resolve("m.jar"), "module_manifest.txt",
                "# header\n"
                + "runtime\t1\t\truntime\tmajestik\t\n"
                + "\n"
                + "   \n"
                + "compiler\t1\tjava_interop\tcompiler\tmajestik\t\n"
                + "# trailing\r\n"
                + "java_interop\t1\truntime\tjava_interop\tmajestik\t\r\n");
        Set<String> provided = EngineModules.providedModules(file);
        assertEquals(List.of("compiler", "java_interop", "runtime"), List.copyOf(provided));
    }

    @Test
    void resultIsUnmodifiable() throws IOException {
        Path file = jar(tmp.resolve("m.jar"), "module_manifest.txt", "runtime\t1\t\n");
        Set<String> provided = EngineModules.providedModules(file);
        assertThrows(UnsupportedOperationException.class, () -> provided.add("x"));
    }

    @Test
    void missingEntryIsIOException() throws IOException {
        Path file = jar(tmp.resolve("other.jar"), "META-INF/MANIFEST.MF", "Manifest-Version: 1.0\n");
        IOException e = assertThrows(IOException.class, () -> EngineModules.providedModules(file));
        assertTrue(e.getMessage().contains("module_manifest.txt"), e.getMessage());
    }

    @Test
    void emptyManifestGivesEmptySet() throws IOException {
        Path file = jar(tmp.resolve("empty.jar"), "module_manifest.txt", "# nothing\n");
        assertTrue(EngineModules.providedModules(file).isEmpty());
    }

    @Test
    void realEngineJarListsRuntimeAndCompiler() throws IOException {
        Path jar = Path.of(System.getProperty("user.home"), ".m2", "repository", "com", "keronic", "majestik",
                "majestik", "2026.11.18.3", "majestik-2026.11.18.3.jar");
        Assumptions.assumeTrue(Files.exists(jar));
        Set<String> provided = EngineModules.providedModules(jar);
        assertTrue(provided.contains("runtime"));
        assertTrue(provided.contains("compiler"));
        assertFalse(provided.contains("# header"));
        assertEquals(15, provided.size());
    }
}
