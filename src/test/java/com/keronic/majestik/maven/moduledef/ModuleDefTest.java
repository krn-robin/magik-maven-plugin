package com.keronic.majestik.maven.moduledef;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

class ModuleDefTest {

    // Shape copied from engine sw_kernel/kernel/predicates/module.def.
    private static final String PREDICATES = """
            predicates\t1

            description
            \tShim module retained for dependents (datastore_geometry_spatial_predicate, ace_core).
            \tpredicate exemplar is now in runtime/core/predicate.magik (task 985).
            end

            requires
            \truntime
            end

            target
            \tmajestik
            end

            ships_in_fat_jar
            \ttrue
            end
            """;

    @Test
    void parsesHeaderAndSections() {
        ModuleDef def = ModuleDef.parse(PREDICATES);
        assertEquals("predicates", def.name());
        assertEquals("1", def.version());
        assertEquals(List.of("runtime"), def.requires());
        assertEquals(List.of("majestik"), def.section("target"));
        assertTrue(def.shipsInFatJar());
        assertEquals("predicates", def.jarBase());
    }

    @Test
    void hiddenAndLanguageAreOneLinersWithoutEnd() {
        ModuleDef def = ModuleDef.parse("""
                munit_base_tests 4
                description
                \tMUnit Tests
                end
                requires
                \tmunit_base 4
                end
                hidden
                language en_gb
                """);
        assertEquals(List.of("munit_base"), def.requires());
        assertEquals(List.of("en_gb"), def.section("language"));
        assertTrue(def.optionalSection("hidden").isPresent());
        assertEquals(List.of(), def.section("hidden"));
    }

    @Test
    void descriptionKeepsHashes() {
        ModuleDef def = ModuleDef.parse("m 2\ndescription\n  issue #12 fixed\nend\n");
        assertEquals(List.of("issue #12 fixed"), def.section("description"));
    }

    @Test
    void perJarModuleWithDefinesJarAndComments() {
        ModuleDef def = ModuleDef.parse("""
                # leading comment
                foo 3
                requires
                  bar      # needed at load time
                  baz 2
                end
                defines_jar
                  foo-lib
                end
                ships_in_fat_jar
                  false
                end
                """);
        assertEquals("foo", def.name());
        assertEquals("3", def.version());
        assertEquals(List.of("bar", "baz"), def.requires());
        assertEquals("foo-lib", def.jarBase());
        assertFalse(def.shipsInFatJar());
    }

    @Test
    void missingVersionDefaultsToOne() {
        assertEquals("1", ModuleDef.parse("solo\n").version());
    }

    @Test
    void rejectsUnterminatedSection() {
        assertThrows(IllegalArgumentException.class, () -> ModuleDef.parse("m 1\nrequires\n  x\n"));
    }

    @Test
    void rejectsEmpty() {
        assertThrows(IllegalArgumentException.class, () -> ModuleDef.parse("# only a comment\n"));
    }

    @Test
    void testCasesComeFromTheArgsOfTheTestStanza() {
        ModuleDef def = ModuleDef.parse("""
                calc_test\t1

                requires
                \tcalc
                \tmunit_base
                end

                test
                \tname\tcalc_test
                \tframework\tmunit
                \targs\tcalc_test_case other_case
                end
                """);

        assertEquals(List.of("calc_test_case", "other_case"), def.testCases());
        assertTrue(ModuleDef.parse("calc\t1\n\nrequires\n\tbar\nend\n").testCases().isEmpty());
    }
}
