package com.keronic.majestik.maven.engine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ModuleJarsTest {

    @TempDir
    Path tmp;

    /** A jar with the given manifest text (or none when null) and no other entries. */
    private Path jar(String name, String manifest) throws IOException {
        Path file = tmp.resolve(name);
        try (OutputStream os = Files.newOutputStream(file); ZipOutputStream zos = new ZipOutputStream(os)) {
            if (manifest != null) {
                zos.putNextEntry(new ZipEntry("META-INF/MANIFEST.MF"));
                zos.write(manifest.getBytes(StandardCharsets.UTF_8));
                zos.closeEntry();
            }
            zos.putNextEntry(new ZipEntry("compiledBootstrap.list"));
            zos.closeEntry();
        }
        return file;
    }

    @Test
    void usesBundleNameFromManifest() throws IOException {
        Path jar = jar("majestik-bar-1.0.jar",
                "Manifest-Version: 1.0\nBundle-Name: bar\nBundle-SymbolicName: majestik.bar\nMagik-Module: true\n");
        assertEquals("bar.jar", ModuleJars.jarFileName(jar));
    }

    @Test
    void ignoresFileNameOfTheJar() throws IOException {
        Path jar = jar("whatever-1.0-SNAPSHOT.jar", "Manifest-Version: 1.0\nBundle-Name: foo\n");
        assertEquals("foo.jar", ModuleJars.jarFileName(jar));
    }

    @Test
    void failsClearlyWhenBundleNameIsAbsent() throws IOException {
        Path jar = jar("plain.jar", "Manifest-Version: 1.0\nMain-Class: x.Y\n");
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> ModuleJars.jarFileName(jar));
        assertTrue(e.getMessage().contains("Bundle-Name"), e.getMessage());
        assertTrue(e.getMessage().contains("plain.jar"), e.getMessage());
    }

    @Test
    void failsWhenManifestIsMissing() throws IOException {
        Path jar = jar("nomf.jar", null);
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> ModuleJars.jarFileName(jar));
        assertTrue(e.getMessage().contains("MANIFEST.MF"), e.getMessage());
    }

    @Test
    void rejectsUnusableBundleName() throws IOException {
        Path jar = jar("bad.jar", "Manifest-Version: 1.0\nBundle-Name: ../evil\n");
        assertThrows(IllegalArgumentException.class, () -> ModuleJars.jarFileName(jar));
    }

    @Test
    void moduleNameIsBundleNameWithoutExtension() throws IOException {
        Path jar = jar("majestik-bar-1.0.jar", "Manifest-Version: 1.0\nBundle-Name: bar\nMagik-Module: true\n");
        assertEquals("bar", ModuleJars.moduleName(jar));
    }
}
