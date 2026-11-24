package com.keronic.majestik.maven.generate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import com.keronic.majestik.maven.generate.ProductScanner.Scan;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ProductScannerTest {

    @TempDir
    Path tmp;

    private void file(String relative, String text) throws IOException {
        Path p = tmp.resolve(relative);
        Files.createDirectories(p.getParent());
        Files.writeString(p, text);
    }

    private void module(String group, String name, String requires) throws IOException {
        file(group + "/" + name + "/module.def", name + " 1\n\nrequires\n\t" + requires + "\nend\n");
    }

    @Test
    void findsModulesTwoLevelsDownSortedAndSkipsSpecialGroupsAndTests() throws IOException {
        file("product.def", "itprod layered_product\n");
        module("modules", "gen_foo", "gen_bar");
        module("modules", "gen_bar", "");
        module("modules", "gen_skip_test", "");
        module("build", "build_mod", "");
        module("test", "test_mod", "");
        module("other", "zed", "");
        module("other", "alpha_test", "");
        file("nested/product.def", "nested layered_product\n");
        module("nested", "inside_nested", "");
        file("target/magik-generate/module.def", "junk 1\nend\n");

        Scan scan = ProductScanner.scan(tmp);

        assertEquals("itprod", scan.productName());
        assertEquals(List.of("modules/gen_bar", "modules/gen_foo", "other/zed"),
                scan.modules().stream().map(ProductScanner.Module::relativePath).toList());
        assertEquals(List.of("gen_bar", "gen_foo", "zed"),
                scan.modules().stream().map(ProductScanner.Module::name).toList());
        assertTrue(scan.skipped().stream().anyMatch(s -> s.startsWith("build/")));
        assertTrue(scan.skipped().stream().anyMatch(s -> s.startsWith("test/")));
        assertTrue(scan.skipped().stream().anyMatch(s -> s.startsWith("nested/")));
        assertTrue(scan.skipped().stream().anyMatch(s -> s.startsWith("modules/gen_skip_test")));
        assertTrue(scan.skipped().stream().anyMatch(s -> s.startsWith("other/alpha_test")));
        assertFalse(scan.skipped().stream().anyMatch(s -> s.contains("target")));
    }

    @Test
    void groupsWithoutModuleDefAreIgnored() throws IOException {
        file("product.def", "p layered_product\n");
        file("modules/not_a_module/readme.txt", "x");
        module("modules", "real", "");

        Scan scan = ProductScanner.scan(tmp);

        assertEquals(List.of("modules/real"),
                scan.modules().stream().map(ProductScanner.Module::relativePath).toList());
    }

    @Test
    void requiresProductDef() {
        assertThrows(IllegalArgumentException.class, () -> ProductScanner.scan(tmp));
    }

    @Test
    void duplicateModuleNamesAcrossGroupsAreRejected() throws IOException {
        file("product.def", "p layered_product\n");
        module("g1", "same", "");
        module("g2", "same", "");

        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> ProductScanner.scan(tmp));
        assertTrue(e.getMessage().contains("same"));
    }

    @Test
    void moduleNamesCollectsNames() throws IOException {
        file("product.def", "p layered_product\n");
        module("modules", "a", "");
        module("modules", "b", "");

        assertEquals(java.util.Set.of("a", "b"), ProductScanner.moduleNames(ProductScanner.scan(tmp).modules()));
    }
}
