package com.keronic.majestik.maven.engine;

import static java.nio.charset.StandardCharsets.ISO_8859_1;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DriverWriterTest {

    @TempDir
    Path tmp;

    @Test
    void replacesAllPlaceholders() {
        String out = DriverWriter.render(Path.of("/opt/builder.zip"), Path.of("/work/comp_root"),
                Path.of("/work/libs"), "my_mod");
        assertFalse(out.contains("${"), out);
        assertTrue(out.contains("majestik:runtime_driver.run(\"/opt/builder.zip\")"), out);
        assertTrue(out.contains("generic_builder.new(\"/work/comp_root\", \"/work/libs\")"), out);
        assertTrue(out.contains("build_one(\"my_mod\")"), out);
        assertTrue(out.contains("MAJESTIK_BUILD_COMPLETE my_mod\""), out);
    }

    @Test
    void convertsBackslashesToForwardSlashes() {
        Path p = tmp.resolve("a\\b");
        String out = DriverWriter.render(p, p, p, "m");
        assertFalse(out.contains("\\"), out);
        assertTrue(out.contains("a/b"), out);
    }

    @Test
    void rejectsQuotesNewlinesAndBadNames() {
        Path quote = tmp.resolve("a\"b");
        assertThrows(IllegalArgumentException.class, () -> DriverWriter.render(quote, tmp, tmp, "m"));
        Path newline = tmp.resolve("a\nb");
        assertThrows(IllegalArgumentException.class, () -> DriverWriter.render(newline, tmp, tmp, "m"));
        assertThrows(IllegalArgumentException.class, () -> DriverWriter.render(tmp, tmp, newline, "m"));
        for (String bad : new String[] {"", "my-mod", "my mod", "a\"b", "x\n", "mod.name"}) {
            assertThrows(IllegalArgumentException.class, () -> DriverWriter.render(tmp, tmp, tmp, bad), bad);
        }
    }

    @Test
    void writeUsesIso88591AndCreatesParents() throws IOException {
        Path libs = tmp.resolve("libsé");
        Path driver = tmp.resolve("x/y/driver.magik");
        Path returned = DriverWriter.write(driver, tmp.resolve("b.zip"), tmp, libs, "my_mod");
        assertTrue(Files.isRegularFile(driver));
        assertTrue(returned.equals(driver));

        byte[] bytes = Files.readAllBytes(driver);
        String expected = DriverWriter.render(tmp.resolve("b.zip"), tmp, libs, "my_mod");
        assertArrayEquals(expected.getBytes(ISO_8859_1), bytes);
        assertTrue(new String(bytes, ISO_8859_1).contains("libsé"));
        assertTrue(bytes.length > 0 && (bytes[bytes.length - 1] == '\n' || bytes[bytes.length - 1] == '$'));
    }

    @Test
    void preloadsAreLoadedAfterTheBuilderAndBeforeBuildOne() {
        String out = DriverWriter.render(Path.of("/opt/builder.zip"), Path.of("/work/comp_root"),
                Path.of("/work/libs"), "foo", List.of("bar", "baz_2"));
        assertFalse(out.contains("${"), out);
        int run = out.indexOf("majestik:runtime_driver.run(");
        int bar = out.indexOf("\tsw:sw_module_manager.load_module(:bar)");
        int baz = out.indexOf("\tsw:sw_module_manager.load_module(:baz_2)");
        int builder = out.indexOf("generic_builder.new(");
        int build = out.indexOf("build_one(\"foo\")");
        assertTrue(run >= 0 && run < bar && bar < baz && baz < builder && builder < build, out);
    }

    @Test
    void withoutPreloadsNoLoadCallIsRendered() {
        String out = DriverWriter.render(Path.of("/b"), Path.of("/c"), Path.of("/l"), "foo");
        assertFalse(out.contains("load_module"), out);
    }

    @Test
    void rejectsBadPreloadNames() {
        for (String bad : new String[] {"", "my-mod", "a)b", "x y", "bar\n"}) {
            assertThrows(IllegalArgumentException.class,
                    () -> DriverWriter.render(tmp, tmp, tmp, "foo", List.of(bad)), bad);
        }
    }
}
