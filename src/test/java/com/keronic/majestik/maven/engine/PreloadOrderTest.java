package com.keronic.majestik.maven.engine;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PreloadOrderTest {

    @TempDir
    Path tmp;

    @Test
    void requirementComesBeforeItsRequirer() {
        // munit_xml_base is listed first, but requires munit_base.
        List<String> sorted = PreloadOrder.sort(List.of("munit_xml_base", "munit_base", "datamodel_engine"),
                Map.of("munit_xml_base", List.of("munit_base"), "munit_base", List.of("datamodel_engine")));
        assertEquals(List.of("datamodel_engine", "munit_base", "munit_xml_base"), sorted);
    }

    @Test
    void unconstrainedOrderIsKept() {
        assertEquals(List.of("b", "a", "c"), PreloadOrder.sort(List.of("b", "a", "c"), Map.of()));
    }

    @Test
    void requirementsOutsideTheSetAreIgnoredAndCyclesTerminate() {
        assertEquals(List.of("b", "a"), PreloadOrder.sort(List.of("a", "b"),
                Map.of("a", List.of("b", "elsewhere"), "b", List.of("a"))));
    }

    @Test
    void readsMagikModuleDependenciesOnly() throws Exception {
        Path pom = tmp.resolve("pom.xml");
        Files.writeString(pom, """
                <project>
                  <dependencies>
                    <dependency><groupId>g</groupId><artifactId>munit_base</artifactId><type>magik-module</type></dependency>
                    <dependency><groupId>g</groupId><artifactId>some_jar</artifactId></dependency>
                    <dependency><groupId>g</groupId><artifactId>magik_mock</artifactId>
                      <type>magik-module</type><scope>test</scope></dependency>
                  </dependencies>
                </project>
                """);
        assertEquals(List.of("munit_base", "magik_mock"), PreloadOrder.parse(pom));
    }

    @Test
    void findsPomBesideJarOrInModuleAboveTarget() throws Exception {
        Path repo = tmp.resolve("repo/x/1.0");
        Files.createDirectories(repo);
        Path jar = repo.resolve("x-1.0.jar");
        Files.writeString(jar, "");
        Files.writeString(repo.resolve("x-1.0.pom"), "<project/>");
        assertEquals(repo.resolve("x-1.0.pom"), PreloadOrder.pomFor(jar));

        Path module = tmp.resolve("mod");
        Path target = Files.createDirectories(module.resolve("target"));
        Path reactorJar = target.resolve("mod-1.0.jar");
        Files.writeString(reactorJar, "");
        Files.writeString(module.resolve("pom.xml"), "<project/>");
        assertEquals(module.resolve("pom.xml"), PreloadOrder.pomFor(reactorJar));
    }
}
