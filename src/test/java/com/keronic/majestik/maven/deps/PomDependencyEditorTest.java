package com.keronic.majestik.maven.deps;

import static com.keronic.majestik.maven.deps.PomDependencyEditor.inSync;
import static com.keronic.majestik.maven.deps.PomDependencyEditor.readMagikDependencies;
import static com.keronic.majestik.maven.deps.PomDependencyEditor.syncMagikDependencies;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import org.junit.jupiter.api.Test;

class PomDependencyEditorTest {

    private static final String SW_CORE_BLOCK = """
            <dependency>
              <groupId>com.example.sw</groupId>
              <artifactId>sw_core</artifactId>
              <version>2.1</version>
              <type>magik-module</type>
            </dependency>
            """;

    private static final String FULL = """
            <?xml version="1.0" encoding="UTF-8"?>
            <project xmlns="http://maven.apache.org/POM/4.0.0">
              <modelVersion>4.0.0</modelVersion>
              <groupId>com.example</groupId>
              <artifactId>app</artifactId>
              <version>1.0</version>
              <packaging>magik-module</packaging>

              <dependencies>
                <!-- Java interop only, not a Magik module -->
                <dependency>
                  <groupId>com.google.guava</groupId>
                  <artifactId>guava</artifactId>
                  <version>33.0.0-jre</version>
                </dependency>
                <dependency>
                  <groupId>com.example.sw</groupId>
                  <artifactId>sw_core</artifactId>
                  <version>2.1</version>
                  <type>magik-module</type>
                </dependency>
                <!--
                <dependency>
                  <groupId>com.example.sw</groupId>
                  <artifactId>old_module</artifactId>
                  <version>0.9</version>
                  <type>magik-module</type>
                </dependency>
                -->
              </dependencies>

              <dependencyManagement>
                <dependencies>
                  <dependency>
                    <groupId>com.example.sw</groupId>
                    <artifactId>managed_module</artifactId>
                    <version>9.9</version>
                    <type>magik-module</type>
                  </dependency>
                </dependencies>
              </dependencyManagement>

              <profiles>
                <profile>
                  <id>extra</id>
                  <dependencies>
                    <dependency>
                      <groupId>com.example.sw</groupId>
                      <artifactId>profile_module</artifactId>
                      <version>1.0</version>
                      <type>magik-module</type>
                    </dependency>
                  </dependencies>
                </profile>
              </profiles>

              <build>
                <plugins>
                  <plugin>
                    <groupId>com.keronic</groupId>
                    <artifactId>magik-maven-plugin</artifactId>
                    <dependencies>
                      <dependency>
                        <groupId>com.example.sw</groupId>
                        <artifactId>plugin_module</artifactId>
                        <version>1.0</version>
                        <type>magik-module</type>
                      </dependency>
                    </dependencies>
                  </plugin>
                </plugins>
              </build>
            </project>
            """;

    private static final String SMALL = """
            <project>
              <modelVersion>4.0.0</modelVersion>
              <dependencies>
                <dependency>
                  <groupId>g</groupId>
                  <artifactId>a</artifactId>
                  <type>magik-module</type>
                </dependency>
              </dependencies>
            </project>
            """;

    private static final String NO_DEPS_WITH_BUILD = """
            <project>
                <modelVersion>4.0.0</modelVersion>
                <build>
                    <plugins/>
                </build>
            </project>
            """;

    private static final String NO_DEPS_NO_BUILD = """
            <project>
                <modelVersion>4.0.0</modelVersion>
            </project>
            """;

    private static final String TAB_POM = tabs("""
            <project>
            ~<modelVersion>4.0.0</modelVersion>
            ~<dependencies>
            ~~<dependency>
            ~~~<groupId>g</groupId>
            ~~~<artifactId>a</artifactId>
            ~~~<type>magik-module</type>
            ~~</dependency>
            ~</dependencies>
            </project>
            """);

    private static final String REORDER = """
            <project>
              <dependencies>
                <dependency>
                  <groupId>g</groupId>
                  <artifactId>a</artifactId>
                  <type>magik-module</type>
                </dependency>
                <dependency>
                  <groupId>x</groupId>
                  <artifactId>guava</artifactId>
                </dependency>
                <dependency>
                  <groupId>g</groupId>
                  <artifactId>b</artifactId>
                  <type>magik-module</type>
                </dependency>
              </dependencies>
            </project>
            """;

    private static final String SCOPED = """
            <project>
              <dependencies>
                <dependency>
                  <groupId>g</groupId>
                  <artifactId>a</artifactId>
                  <version>1.0</version>
                  <scope>provided</scope>
                  <type>magik-module</type>
                </dependency>
              </dependencies>
            </project>
            """;

    private static String tabs(String s) {
        return s.replace('~', '\t');
    }

    private static Coordinate c(String text) {
        return Coordinate.parse(text);
    }

    private static List<Coordinate> cs(String... texts) {
        return java.util.Arrays.stream(texts).map(Coordinate::parse).toList();
    }

    // ---- reading ---------------------------------------------------------------------------------

    @Test
    void readsOnlyProjectLevelMagikDependencies() {
        assertEquals(List.of(c("com.example.sw:sw_core:2.1")), readMagikDependencies(FULL));
    }

    @Test
    void ignoresCommentedOutDependency() {
        assertFalse(readMagikDependencies(FULL).stream().anyMatch(d -> d.artifactId().equals("old_module")));
    }

    @Test
    void versionIsNullWhenAbsent() {
        assertEquals(List.of(c("g:a")), readMagikDependencies(SMALL));
    }

    @Test
    void inSyncComparesOrderAndVersions() {
        assertTrue(inSync(FULL, cs("com.example.sw:sw_core:2.1")));
        assertFalse(inSync(FULL, cs("com.example.sw:sw_core:2.2")));
        assertFalse(inSync(FULL, cs()));
        assertFalse(inSync(FULL, cs("com.example.sw:sw_core")));
    }

    // ---- editing ---------------------------------------------------------------------------------

    @Test
    void addsNewDependencyAfterLastExisting() {
        String expected = """
                <project>
                  <modelVersion>4.0.0</modelVersion>
                  <dependencies>
                    <dependency>
                      <groupId>g</groupId>
                      <artifactId>a</artifactId>
                      <type>magik-module</type>
                    </dependency>
                    <dependency>
                      <groupId>g</groupId>
                      <artifactId>b</artifactId>
                      <version>1.0</version>
                      <type>magik-module</type>
                    </dependency>
                  </dependencies>
                </project>
                """;
        assertEquals(expected, syncMagikDependencies(SMALL, cs("g:a", "g:b:1.0")));
    }

    @Test
    void addsNewDependencyAfterNonMagikDependencyAtTheEnd() {
        String result = syncMagikDependencies(FULL, cs("com.example.sw:sw_core:2.1", "com.example.sw:sw_extra:1.0"));
        String extra = """
                    <dependency>
                      <groupId>com.example.sw</groupId>
                      <artifactId>sw_extra</artifactId>
                      <version>1.0</version>
                      <type>magik-module</type>
                    </dependency>
                """;
        assertEquals(FULL.replace(SW_CORE_BLOCK.indent(4), SW_CORE_BLOCK.indent(4) + extra), result);
    }

    @Test
    void addsDependenciesWhenProjectHasNoDependenciesAndBuildFollows() {
        String expected = """
                <project>
                    <modelVersion>4.0.0</modelVersion>
                    <dependencies>
                        <dependency>
                            <groupId>g</groupId>
                            <artifactId>a</artifactId>
                            <version>1.0</version>
                            <type>magik-module</type>
                        </dependency>
                    </dependencies>
                    <build>
                        <plugins/>
                    </build>
                </project>
                """;
        assertEquals(expected, syncMagikDependencies(NO_DEPS_WITH_BUILD, cs("g:a:1.0")));
    }

    @Test
    void addsDependenciesWhenProjectHasNoDependenciesAndNoBuild() {
        String expected = """
                <project>
                    <modelVersion>4.0.0</modelVersion>
                    <dependencies>
                        <dependency>
                            <groupId>g</groupId>
                            <artifactId>a</artifactId>
                            <version>1.0</version>
                            <type>magik-module</type>
                        </dependency>
                    </dependencies>
                </project>
                """;
        assertEquals(expected, syncMagikDependencies(NO_DEPS_NO_BUILD, cs("g:a:1.0")));
    }

    @Test
    void noChangeWhenNothingWantedAndNoDependenciesElement() {
        assertEquals(NO_DEPS_NO_BUILD, syncMagikDependencies(NO_DEPS_NO_BUILD, cs()));
    }

    @Test
    void addsIntoEmptyDependenciesElement() {
        String pom = "<project>\n  <dependencies/>\n</project>\n";
        String result = syncMagikDependencies(pom, cs("g:a:1.0"));
        assertTrue(inSync(result, cs("g:a:1.0")));
        assertTrue(result.startsWith("<project>\n  <dependencies>\n"));
        assertTrue(result.endsWith("  </dependencies>\n</project>\n"));
    }

    @Test
    void removesUnwantedMagikDependencyWithItsLines() {
        assertEquals(FULL.replace(SW_CORE_BLOCK.indent(4), ""), syncMagikDependencies(FULL, cs()));
    }

    @Test
    void reordersByMovingDependencies() {
        String expected = """
                <project>
                  <dependencies>
                    <dependency>
                      <groupId>g</groupId>
                      <artifactId>b</artifactId>
                      <type>magik-module</type>
                    </dependency>
                    <dependency>
                      <groupId>g</groupId>
                      <artifactId>a</artifactId>
                      <type>magik-module</type>
                    </dependency>
                    <dependency>
                      <groupId>x</groupId>
                      <artifactId>guava</artifactId>
                    </dependency>
                  </dependencies>
                </project>
                """;
        assertEquals(expected, syncMagikDependencies(REORDER, cs("g:b", "g:a")));
    }

    @Test
    void changesOnlyTheVersionOfAKeptDependency() {
        String expected = FULL.replace("<version>2.1</version>", "<version>2.2</version>");
        assertEquals(expected, syncMagikDependencies(FULL, cs("com.example.sw:sw_core:2.2")));
    }

    @Test
    void removesVersionWhenWantedWithoutOne() {
        assertEquals(FULL.replace("      <version>2.1</version>\n", ""),
                syncMagikDependencies(FULL, cs("com.example.sw:sw_core")));
    }

    @Test
    void keepsExtraChildrenOfAKeptDependency() {
        assertEquals(SCOPED, syncMagikDependencies(SCOPED, cs("g:a:1.0")));
        assertEquals(SCOPED.replace("<version>1.0</version>", "<version>2.0</version>"),
                syncMagikDependencies(SCOPED, cs("g:a:2.0")));
    }

    @Test
    void preservesCommentsAndNonMagikDependenciesByteForByte() {
        String result = syncMagikDependencies(FULL, cs("com.example.sw:sw_core:2.1", "com.example.sw:sw_extra:1.0"));
        assertTrue(result.contains("<!-- Java interop only, not a Magik module -->"));
        assertTrue(result.contains("<!--\n    <dependency>\n      <groupId>com.example.sw</groupId>"));
        assertTrue(result.contains("<dependencyManagement>"));
        assertTrue(result.contains("<artifactId>managed_module</artifactId>"));
        assertTrue(result.contains("<artifactId>profile_module</artifactId>"));
        assertTrue(result.contains("<artifactId>plugin_module</artifactId>"));
    }

    @Test
    void ignoresDependencyManagementProfilesAndPluginDependencies() {
        // Wanting nothing removes only the project-level Magik dependency; the other three stay in the text.
        String result = syncMagikDependencies(FULL, cs());
        assertEquals(List.of(), readMagikDependencies(result));
        assertTrue(result.contains("<artifactId>managed_module</artifactId>"));
        assertTrue(result.contains("<artifactId>profile_module</artifactId>"));
        assertTrue(result.contains("<artifactId>plugin_module</artifactId>"));
    }

    @Test
    void tabIndentedPomGetsTabIndentation() {
        String expected = tabs("""
                <project>
                ~<modelVersion>4.0.0</modelVersion>
                ~<dependencies>
                ~~<dependency>
                ~~~<groupId>g</groupId>
                ~~~<artifactId>a</artifactId>
                ~~~<version>1.0</version>
                ~~~<type>magik-module</type>
                ~~</dependency>
                ~~<dependency>
                ~~~<groupId>g</groupId>
                ~~~<artifactId>b</artifactId>
                ~~~<type>magik-module</type>
                ~~</dependency>
                ~</dependencies>
                </project>
                """);
        assertEquals(expected, syncMagikDependencies(TAB_POM, cs("g:a:1.0", "g:b")));
    }

    @Test
    void fourSpacePomKeepsFourSpaceIndentation() {
        String pom = """
                <project>
                    <dependencies>
                        <dependency>
                            <groupId>g</groupId>
                            <artifactId>a</artifactId>
                            <type>magik-module</type>
                        </dependency>
                    </dependencies>
                </project>
                """;
        String expected = """
                <project>
                    <dependencies>
                        <dependency>
                            <groupId>g</groupId>
                            <artifactId>a</artifactId>
                            <type>magik-module</type>
                        </dependency>
                        <dependency>
                            <groupId>g</groupId>
                            <artifactId>b</artifactId>
                            <version>2.0</version>
                            <type>magik-module</type>
                        </dependency>
                    </dependencies>
                </project>
                """;
        assertEquals(expected, syncMagikDependencies(pom, cs("g:a", "g:b:2.0")));
    }

    @Test
    void rejectsPomWithoutProject() {
        assertThrows(IllegalArgumentException.class, () -> readMagikDependencies("<other/>"));
    }

    // ---- invariants ------------------------------------------------------------------------------

    @Test
    void roundTripIsIdentity() {
        for (String pom : List.of(FULL, SMALL, TAB_POM, NO_DEPS_WITH_BUILD, NO_DEPS_NO_BUILD, REORDER, SCOPED)) {
            assertEquals(pom, syncMagikDependencies(pom, readMagikDependencies(pom)), pom);
        }
    }

    @Test
    void syncIsIdempotent() {
        List<List<Coordinate>> wantedSets = List.of(
                cs(),
                cs("g:a"),
                cs("g:a:1.0", "g:b"),
                cs("g:b", "g:a:2.0"),
                cs("com.example.sw:sw_core:2.1", "com.example.sw:sw_extra:3.0"),
                cs("g:c:3.0"));
        for (String pom : List.of(FULL, SMALL, TAB_POM, NO_DEPS_WITH_BUILD, REORDER, SCOPED)) {
            for (List<Coordinate> wanted : wantedSets) {
                String once = syncMagikDependencies(pom, wanted);
                assertTrue(inSync(once, wanted), once);
                assertEquals(once, syncMagikDependencies(once, wanted));
            }
        }
    }
}
