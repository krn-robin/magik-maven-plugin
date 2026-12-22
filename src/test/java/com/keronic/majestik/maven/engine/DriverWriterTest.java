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
        assertFalse(out.contains("runtime_driver.run"), out);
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
        Path body = driver.resolveSibling("driver-body.magik");
        assertArrayEquals(expected.getBytes(ISO_8859_1), Files.readAllBytes(body));
        assertTrue(new String(Files.readAllBytes(body), ISO_8859_1).contains("libsé"));
        String loader = new String(bytes, ISO_8859_1);
        assertTrue(loader.contains("majestik:runtime_driver.run(\"" + tmp.resolve("b.zip").toString().replace('\\', '/') + "\")"), loader);
        assertTrue(loader.contains("majestik:runtime_driver.run(\"" + body.toString().replace('\\', '/') + "\")"), loader);
        assertFalse(expected.contains("runtime_driver.run"), expected);
    }

    @Test
    void preloadsAreLoadedAfterTheBuilderAndBeforeBuildOne() {
        String out = DriverWriter.render(Path.of("/opt/builder.zip"), Path.of("/work/comp_root"),
                Path.of("/work/libs"), "foo", List.of("bar", "baz_2"));
        assertFalse(out.contains("${"), out);
        int bar = out.indexOf("\tsw:sw_module_manager.load_module(:bar)");
        int baz = out.indexOf("\tsw:sw_module_manager.load_module(:baz_2)");
        int builder = out.indexOf("generic_builder.new(");
        int build = out.indexOf("build_one(\"foo\")");
        assertTrue(bar >= 0 && bar < baz && baz < builder && builder < build, out);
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
