package com.keronic.majestik.maven.engine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;

class TestDriversTest {

    @Test
    void theCompileDriverBuildsFromTheGroupDirectoryAndPreloadsDependencies() {
        String text = TestDrivers.renderCompile(Path.of("/w/generic_builder.magik"), Path.of("/w/comp_root/p/modules"),
                Path.of("/w/libs"), "calc_test", "calc_test", List.of("calc"));

        assertTrue(text.contains("majestik:runtime_driver.run(\"/w/generic_builder.magik\")"), text);
        assertTrue(text.contains("\tsw:sw_module_manager.load_module(:calc)"), text);
        assertTrue(text.contains("majestik:generic_builder.new(\"/w/comp_root/p/modules\", \"/w/libs\")"), text);
        assertTrue(text.contains("gb.module_source_files(\"calc_test\")"), text);
        assertTrue(text.contains("write_jar(\"/w/libs/calc_test.jar\", \"majestik\", \"calc_test\""), text);
        assertTrue(text.contains("MAJESTIK_BUILD_COMPLETE calc_test"), text);
        assertFalse(text.contains("build_one("), "a *_test module must not go through build_one");
        assertFalse(text.contains("${"), text);
    }

    @Test
    void theRunDriverStartsMunitLoadsDependenciesAndRunsEachTestClass() {
        String text = TestDrivers.renderRun("calc_test", List.of("calc"), List.of("calc_test_case", "other_case"),
                "magik.majestik.munit__", "magik.majestik.calc_test__");

        int munit = text.indexOf("run_transients(cmr.system_class_loader(), \"magik.majestik.munit__\")");
        int load = text.indexOf("load_module(:calc)");
        int tests = text.indexOf("run_transients(cmr.system_class_loader(), \"magik.majestik.calc_test__\")");
        assertTrue(munit >= 0 && load > munit && tests > load, text);
        assertTrue(text.contains("\tcalc_test_case.new(_unset).suite().run(result)"), text);
        assertTrue(text.contains("\tother_case.new(_unset).suite().run(result)"), text);
        assertTrue(text.contains("MAJESTIK_TESTS_COMPLETE calc_test"), text);
        assertTrue(text.contains("sw:write(\"RESULT \""), text);
        assertFalse(text.contains("${"), text);
    }

    @Test
    void aRunDriverWithoutTestClassesIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> TestDrivers.renderRun("calc_test", List.of(), List.of(),
                "magik.majestik.munit__", "magik.majestik.calc_test__"));
    }

    @Test
    void namesThatWouldBreakTheDriverAreRefused() {
        assertThrows(IllegalArgumentException.class, () -> TestDrivers.renderRun("calc_test", List.of(),
                List.of("bad name()"), "magik.majestik.munit__", "magik.majestik.calc_test__"));
        assertThrows(IllegalArgumentException.class, () -> TestDrivers.renderRun("calc_test", List.of("x\")"),
                List.of("a"), "magik.majestik.munit__", "magik.majestik.calc_test__"));
        assertThrows(IllegalArgumentException.class, () -> TestDrivers.renderRun("calc_test", List.of(),
                List.of("a"), "magik.majestik.munit__", "not a prefix"));
    }

    @Test
    void anUnknownPlaceholderFailsLoudly() {
        assertThrows(IllegalStateException.class, () -> TestDrivers.substitute("x ${nope} y", java.util.Map.of()));
    }
}
