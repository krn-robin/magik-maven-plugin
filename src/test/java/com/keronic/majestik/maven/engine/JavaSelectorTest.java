package com.keronic.majestik.maven.engine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.keronic.majestik.maven.engine.JavaSelector.Selection;
import com.keronic.majestik.maven.engine.JavaSelector.Source;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;

class JavaSelectorTest {

    private static final Path DEFAULT = Path.of("/jvm/bin/java");

    @Test
    void explicitWinsOverToolchainAndDefault() {
        AtomicBoolean asked = new AtomicBoolean();
        Selection s = JavaSelector.select("/opt/jdk/bin/java", () -> {
            asked.set(true);
            return "/tc/bin/java";
        }, DEFAULT);
        assertEquals(new Selection("/opt/jdk/bin/java", Source.EXPLICIT), s);
        assertEquals(false, asked.get(), "toolchain must not be looked up when explicit is set");
    }

    @Test
    void toolchainWinsOverDefault() {
        Selection s = JavaSelector.select(null, () -> "/tc/bin/java", DEFAULT);
        assertEquals(new Selection("/tc/bin/java", Source.TOOLCHAIN), s);
    }

    @Test
    void defaultWhenNothingElseIsSet() {
        assertEquals(new Selection(DEFAULT.toString(), Source.DEFAULT), JavaSelector.select(null, () -> null, DEFAULT));
        assertEquals(new Selection(DEFAULT.toString(), Source.DEFAULT), JavaSelector.select(null, null, DEFAULT));
    }

    @Test
    void blankValuesCountAsUnset() {
        assertEquals(new Selection("/tc/bin/java", Source.TOOLCHAIN),
                JavaSelector.select("  ", () -> " /tc/bin/java ", DEFAULT));
        assertEquals(new Selection(DEFAULT.toString(), Source.DEFAULT), JavaSelector.select("", () -> "  ", DEFAULT));
    }

    @Test
    void explicitValueIsStripped() {
        assertEquals(new Selection("/opt/java", Source.EXPLICIT), JavaSelector.select(" /opt/java ", null, DEFAULT));
    }

    @Test
    void selectionRejectsBlankJava() {
        assertThrows(IllegalArgumentException.class, () -> new Selection(" ", Source.DEFAULT));
    }
}
