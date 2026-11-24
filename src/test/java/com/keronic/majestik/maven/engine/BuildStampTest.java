package com.keronic.majestik.maven.engine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.SortedMap;
import java.util.TreeMap;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class BuildStampTest {

    @TempDir
    Path tmp;

    private Path module;
    private Path work;
    private Path builder;

    @BeforeEach
    void setUp() throws IOException {
        module = tmp.resolve("mod");
        work = module.resolve("target/magik");
        Files.createDirectories(module.resolve("source"));
        Files.writeString(module.resolve("module.def"), "my_mod 1.0\nend\n");
        Files.writeString(module.resolve("load_list.txt"), "source/a.magik\n");
        Files.writeString(module.resolve("source/a.magik"), "_package user\n");
        Files.writeString(module.resolve("pom.xml"), "<project/>");
        builder = tmp.resolve("generic_builder.magik");
        Files.writeString(builder, "builder v1");
    }

    private static SortedMap<String, String> settings(String engine) {
        SortedMap<String, String> s = new TreeMap<>();
        s.put("engine", engine);
        s.put("plugin", "0.1.0");
        s.put("product", "prod");
        s.put("group", "modules");
        s.put("jvmArgs", "");
        return s;
    }

    private String stamp() throws IOException {
        return BuildStamp.compute(module, work, builder, Optional.empty(), settings("2026.11.18.3"));
    }

    @Test
    void sameInputsGiveSameStamp() throws IOException {
        assertEquals(stamp(), stamp());
    }

    @Test
    void changeInSourceFileChangesStamp() throws IOException {
        String before = stamp();
        Files.writeString(module.resolve("source/a.magik"), "_package user\n_pragma(x)\n");
        assertNotEquals(before, stamp());
    }

    @Test
    void addedSourceFileChangesStamp() throws IOException {
        String before = stamp();
        Files.writeString(module.resolve("source/b.magik"), "_package user\n");
        assertNotEquals(before, stamp());
    }

    @Test
    void changeInModuleDefChangesStamp() throws IOException {
        String before = stamp();
        Files.writeString(module.resolve("module.def"), "my_mod 1.0\nrequires\n\tbar\nend\n");
        assertNotEquals(before, stamp());
    }

    @Test
    void changeInLoadListChangesStamp() throws IOException {
        String before = stamp();
        Files.writeString(module.resolve("load_list.txt"), "source/a.magik\nsource/b.magik\n");
        assertNotEquals(before, stamp());
    }

    @Test
    void changeInExcludedFilesDoesNotChangeStamp() throws IOException {
        String before = stamp();
        Files.writeString(module.resolve("pom.xml"), "<project><version>2</version></project>");
        Files.writeString(module.resolve("build.log"), "invoker output");
        Files.writeString(module.resolve(".hidden"), "h");
        Files.createDirectories(module.resolve("target/classes"));
        Files.writeString(module.resolve("target/classes/x.class"), "x");
        Files.createDirectories(module.resolve("source/.cache"));
        Files.writeString(module.resolve("source/.cache/x"), "x");
        Files.createDirectories(work.resolve("libs"));
        Files.writeString(work.resolve("libs/my_mod.jar"), "jar");
        assertEquals(before, stamp());
    }

    @Test
    void nestedBuildLogIsFingerprinted() throws IOException {
        String before = stamp();
        Files.createDirectories(module.resolve("source/nested"));
        Files.writeString(module.resolve("source/nested/build.log"), "kept");
        assertNotEquals(before, stamp());
    }

    @Test
    void changeInEngineVersionChangesStamp() throws IOException {
        String v1 = stamp();
        String v2 = BuildStamp.compute(module, work, builder, Optional.empty(), settings("2026.12.01.1"));
        assertNotEquals(v1, v2);
    }

    @Test
    void changeInBuilderChangesStamp() throws IOException {
        String before = stamp();
        Files.writeString(builder, "builder v2");
        assertNotEquals(before, stamp());
    }

    @Test
    void changeInProductDefChangesStamp() throws IOException {
        Path productDef = tmp.resolve("product.def");
        Files.writeString(productDef, "prod layered_product\n");
        String before = BuildStamp.compute(module, work, builder, Optional.of(productDef), settings("v"));
        Files.writeString(productDef, "prod layered_product\n  extra\n");
        assertNotEquals(before, BuildStamp.compute(module, work, builder, Optional.of(productDef), settings("v")));
    }

    @Test
    void settingsOtherThanEngineChangeStamp() throws IOException {
        String before = stamp();
        SortedMap<String, String> s = settings("2026.11.18.3");
        s.put("jvmArgs", "-Xmx2g");
        assertNotEquals(before, BuildStamp.compute(module, work, builder, Optional.empty(), s));
    }

    @Test
    void workDirectoryInsideModuleIsNotFingerprinted() throws IOException {
        String before = stamp();
        Path inside = module.resolve("build");
        Files.createDirectories(inside.resolve("comp_root"));
        Files.writeString(inside.resolve("comp_root/x.magik"), "generated");
        Path work2 = inside;
        assertEquals(before, BuildStamp.compute(module, work2, builder, Optional.empty(), settings("2026.11.18.3")));
    }

    @Test
    void writeReadDeleteRoundTrip() throws IOException {
        assertTrue(BuildStamp.read(work).isEmpty());
        BuildStamp.write(work, "abc123");
        assertEquals(Optional.of("abc123"), BuildStamp.read(work));
        assertTrue(Files.isRegularFile(work.resolve(BuildStamp.FILE_NAME)));
        BuildStamp.delete(work);
        assertFalse(Files.exists(work.resolve(BuildStamp.FILE_NAME)));
        BuildStamp.delete(work);
    }

    private Path dependency(String name, String content) throws IOException {
        Path jar = tmp.resolve(name);
        Files.writeString(jar, content);
        return jar;
    }

    private String stampWithDeps(List<RuntimeAssembler.JarEntry> deps) throws IOException {
        return BuildStamp.compute(module, work, builder, Optional.empty(), settings("2026.11.18.3"), deps);
    }

    @Test
    void dependencyJarsAreFingerprinted() throws IOException {
        Path bar = dependency("bar-1.0.jar", "bar v1");
        RuntimeAssembler.JarEntry barEntry = new RuntimeAssembler.JarEntry("bar.jar", bar);

        assertEquals(stampWithDeps(List.of(barEntry)), stampWithDeps(List.of(barEntry)));
        assertNotEquals(stamp(), stampWithDeps(List.of(barEntry)));
    }

    @Test
    void changedDependencyContentChangesStamp() throws IOException {
        Path bar = dependency("bar-1.0.jar", "bar v1");
        String before = stampWithDeps(List.of(new RuntimeAssembler.JarEntry("bar.jar", bar)));
        Files.writeString(bar, "bar v2");
        String after = stampWithDeps(List.of(new RuntimeAssembler.JarEntry("bar.jar", bar)));

        assertNotEquals(before, after);
    }

    @Test
    void dependencyFileNameAndOrderInListDoNotMatter() throws IOException {
        Path bar = dependency("bar-1.0.jar", "bar v1");
        Path baz = dependency("baz-1.0.jar", "baz v1");
        RuntimeAssembler.JarEntry barEntry = new RuntimeAssembler.JarEntry("bar.jar", bar);
        RuntimeAssembler.JarEntry bazEntry = new RuntimeAssembler.JarEntry("baz.jar", baz);

        assertEquals(stampWithDeps(List.of(barEntry, bazEntry)),
                stampWithDeps(List.of(bazEntry, barEntry)));
        assertNotEquals(stampWithDeps(List.of(barEntry)),
                stampWithDeps(List.of(new RuntimeAssembler.JarEntry("other.jar", bar))));
    }
}
