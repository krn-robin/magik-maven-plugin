package com.keronic.majestik.maven.engine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CompiledBootstrapTest {

    @TempDir
    Path tmp;

    @Test
    void theCommonPrefixOfTheTransientsEndsAtTheModuleSeparator() {
        String text = "class_info class_info\n"
                + "# rt-transient magik.majestik.calc_test__calc_test_case__76\n"
                + "# rt-transient magik.majestik.calc_test__helper__77\n";

        assertEquals("magik.majestik.calc_test__", CompiledBootstrap.prefixOf(text, "calc_test.jar"));
    }

    @Test
    void readsThePrefixFromTheJar() throws IOException {
        Path jar = tmp.resolve("munit.jar");
        try (OutputStream os = Files.newOutputStream(jar); ZipOutputStream zip = new ZipOutputStream(os)) {
            zip.putNextEntry(new ZipEntry("compiledBootstrap.list"));
            zip.write("class_info class_info\n# rt-transient magik.majestik.munit__conditions__76\n"
                    .getBytes(java.nio.charset.StandardCharsets.UTF_8));
            zip.closeEntry();
        }

        assertEquals("magik.majestik.munit__", CompiledBootstrap.transientPrefix(jar));
    }

    @Test
    void aJarWithoutTransientsIsRejected() {
        assertThrows(IllegalStateException.class,
                () -> CompiledBootstrap.prefixOf("class_info class_info\n", "empty.jar"));
    }

    @Test
    void transientsWithDifferentPrefixesAreRejected() {
        assertThrows(IllegalStateException.class, () -> CompiledBootstrap.prefixOf(
                "# rt-transient magik.majestik.a__x__1\n# rt-transient magik.majestik.b__y__2\n", "mixed.jar"));
    }
}
