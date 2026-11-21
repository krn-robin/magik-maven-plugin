package com.keronic.majestik.maven.engine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.keronic.majestik.maven.engine.CompRootStager.StagedModule;
import com.keronic.majestik.maven.moduledef.ModuleDef;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CompRootStagerTest {

    private static final String MODULE_DEF = "my_mod 1.0\n\tignored\n";
    private static final String NOT_FAT_JAR = "ships_in_fat_jar\n\tfalse\nend\n";

    @TempDir
    Path tmp;

    /** Writes a module.def (not shipped in fat jar) and a source file into {@code dir}. */
    private static Path module(Path dir, String name) throws IOException {
        Files.createDirectories(dir.resolve("source"));
        Files.writeString(dir.resolve("module.def"), name + " 1.0\n" + NOT_FAT_JAR);
        Files.writeString(dir.resolve("load_list.txt"), "source/a.magik\n");
        Files.writeString(dir.resolve("source/a.magik"), "_package user\n");
        return dir;
    }

    private static ModuleDef def(Path moduleDir) throws IOException {
        return ModuleDef.read(moduleDir.resolve("module.def"));
    }

    @Test
    void generatesProductDefWhenNoneGiven() throws IOException {
        Path mod = module(tmp.resolve("basedir"), "my_mod");
        Path root = tmp.resolve("comp_root");
        CompRootStager.stage(mod, def(mod), "prod", "modules", root, Optional.empty());
        assertEquals("prod layered_product\n", Files.readString(root.resolve("prod/product.def")));
    }

    @Test
    void copiesProductDefWhenGiven() throws IOException {
        Path mod = module(tmp.resolve("basedir"), "my_mod");
        Path pd = tmp.resolve("product.def");
        Files.writeString(pd, "# c\nmyprod layered_product\n  extra\n");
        Path root = tmp.resolve("comp_root");
        CompRootStager.stage(mod, def(mod), "myprod", "modules", root, Optional.of(pd));
        assertEquals(Files.readString(pd), Files.readString(root.resolve("myprod/product.def")));
    }

    @Test
    void destinationIsNamedAfterModuleDefNotDirectory() throws IOException {
        Path mod = module(tmp.resolve("checkout-folder"), "my_mod");
        Path root = tmp.resolve("comp_root");
        StagedModule s = CompRootStager.stage(mod, def(mod), "prod", "modules", root, Optional.empty());
        Path dest = root.resolve("prod/modules/my_mod");
        assertTrue(Files.isRegularFile(dest.resolve("module.def")));
        assertTrue(Files.isRegularFile(dest.resolve("source/a.magik")));
        assertTrue(Files.isRegularFile(dest.resolve("load_list.txt")));
        assertFalse(Files.exists(root.resolve("prod/modules/checkout-folder")));
        assertEquals(dest.toAbsolutePath().normalize(), s.moduleRoot());
        assertEquals("my_mod", s.moduleName());
        assertEquals("prod", s.product());
        assertEquals("modules", s.group());
    }

    @Test
    void excludesTargetPomAndDotFiles() throws IOException {
        Path base = module(tmp.resolve("basedir"), "my_mod");
        Files.createDirectories(base.resolve("target/classes"));
        Files.writeString(base.resolve("target/classes/x.class"), "x");
        Files.writeString(base.resolve("pom.xml"), "<project/>");
        Files.createDirectories(base.resolve(".git"));
        Files.writeString(base.resolve(".git/HEAD"), "ref");
        Files.writeString(base.resolve(".hidden"), "h");
        Files.createDirectories(base.resolve("source/target"));
        Files.writeString(base.resolve("source/target/keep.magik"), "kept");
        Path root = tmp.resolve("comp_root");

        CompRootStager.stage(base, def(base), "prod", "modules", root, Optional.empty());

        Path dest = root.resolve("prod/modules/my_mod");
        assertFalse(Files.exists(dest.resolve("target")));
        assertFalse(Files.exists(dest.resolve("pom.xml")));
        assertFalse(Files.exists(dest.resolve(".git")));
        assertFalse(Files.exists(dest.resolve(".hidden")));
        assertTrue(Files.isRegularFile(dest.resolve("source/target/keep.magik")));
    }

    @Test
    void excludesTopLevelBuildLogButKeepsNestedOne() throws IOException {
        Path base = module(tmp.resolve("basedir"), "my_mod");
        Files.writeString(base.resolve("build.log"), "invoker output");
        Files.createDirectories(base.resolve("source/nested"));
        Files.writeString(base.resolve("source/nested/build.log"), "kept");
        Path root = tmp.resolve("comp_root");

        CompRootStager.stage(base, def(base), "prod", "modules", root, Optional.empty());

        Path dest = root.resolve("prod/modules/my_mod");
        assertFalse(Files.exists(dest.resolve("build.log")));
        assertTrue(Files.isRegularFile(dest.resolve("source/nested/build.log")));
    }

    @Test
    void compRootInsideModuleDirIsNotRecursedInto() throws IOException {
        Path base = module(tmp.resolve("basedir"), "my_mod");
        Path root = base.resolve("build/comp_root");
        CompRootStager.stage(base, def(base), "prod", "modules", root, Optional.empty());
        CompRootStager.stage(base, def(base), "prod", "modules", root, Optional.empty());
        Path dest = root.resolve("prod/modules/my_mod");
        assertFalse(Files.exists(dest.resolve("build")));
        assertFalse(Files.exists(dest.resolve("comp_root")));
        assertTrue(Files.isRegularFile(dest.resolve("module.def")));
    }

    @Test
    void restageRemovesStaleFiles() throws IOException {
        Path mod = module(tmp.resolve("basedir"), "my_mod");
        Path root = tmp.resolve("comp_root");
        CompRootStager.stage(mod, def(mod), "prod", "modules", root, Optional.empty());
        Path dest = root.resolve("prod/modules/my_mod");
        assertTrue(Files.exists(dest.resolve("source/a.magik")));

        Files.delete(mod.resolve("source/a.magik"));
        Files.writeString(mod.resolve("source/b.magik"), "_package user\n");
        Files.writeString(dest.resolve("stale.txt"), "old");

        CompRootStager.stage(mod, def(mod), "prod", "modules", root, Optional.empty());
        assertFalse(Files.exists(dest.resolve("source/a.magik")));
        assertFalse(Files.exists(dest.resolve("stale.txt")));
        assertTrue(Files.isRegularFile(dest.resolve("source/b.magik")));
    }

    @Test
    void rejectsReservedGroups() throws IOException {
        Path mod = module(tmp.resolve("basedir"), "my_mod");
        for (String group : new String[] {"build", "test"}) {
            IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> CompRootStager.stage(
                    mod, def(mod), "prod", group, tmp.resolve("cr"), Optional.empty()));
            assertTrue(e.getMessage().contains(group), e.getMessage());
        }
    }

    @Test
    void rejectsTestSuffixedModule() throws IOException {
        Path mod = module(tmp.resolve("basedir"), "my_mod_test");
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> CompRootStager.stage(
                mod, def(mod), "prod", "modules", tmp.resolve("cr"), Optional.empty()));
        assertTrue(e.getMessage().contains("_test"), e.getMessage());
    }

    @Test
    void rejectsFatJarModuleWithHelpfulMessage() throws IOException {
        Path mod = tmp.resolve("basedir");
        Files.createDirectories(mod);
        Files.writeString(mod.resolve("module.def"), "my_mod 1.0\n");
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> CompRootStager.stage(
                mod, def(mod), "prod", "modules", tmp.resolve("cr"), Optional.empty()));
        assertTrue(e.getMessage().contains("ships_in_fat_jar"), e.getMessage());
        assertTrue(e.getMessage().contains("false"), e.getMessage());
    }

    @Test
    void rejectsDirectoryWithoutModuleDef() throws IOException {
        Path mod = tmp.resolve("basedir");
        Files.createDirectories(mod);
        ModuleDef d = ModuleDef.parse("my_mod 1.0\n" + NOT_FAT_JAR);
        assertThrows(IllegalArgumentException.class, () -> CompRootStager.stage(
                mod, d, "prod", "modules", tmp.resolve("cr"), Optional.empty()));
    }

    @Test
    void findProductDefWalksUpAndSkipsModuleDir() throws IOException {
        Path top = tmp.resolve("top");
        Path mod = top.resolve("a/b/mod");
        Files.createDirectories(mod);
        Files.writeString(top.resolve("product.def"), "p layered_product\n");
        Optional<Path> found = CompRootStager.findProductDef(mod);
        assertEquals(Optional.of(top.resolve("product.def")), found);

        Files.writeString(mod.resolve("product.def"), "self layered_product\n");
        assertEquals(Optional.of(top.resolve("product.def")), CompRootStager.findProductDef(mod));
    }

    @Test
    void productNameParsesFirstToken() throws IOException {
        Path pd = tmp.resolve("product.def");
        Files.writeString(pd, "\n# comment\n\n   prod_x  layered_product extra\nother y\n", StandardCharsets.UTF_8);
        assertEquals("prod_x", CompRootStager.productName(pd));

        Path empty = tmp.resolve("empty.def");
        Files.writeString(empty, "# only comments\n\n");
        assertThrows(IllegalArgumentException.class, () -> CompRootStager.productName(empty));
    }
}
