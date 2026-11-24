package com.keronic.majestik.maven.generate;

import com.keronic.majestik.maven.engine.CompRootStager;
import com.keronic.majestik.maven.moduledef.ModuleDef;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Stream;

/**
 * Finds the modules of a Smallworld product tree, the way the engine's {@code generic_builder} does: a product is a
 * directory with {@code product.def}; its modules are {@code <group>/<module>/module.def}, two levels below it.
 *
 * <p>Skipped, each with a reason: groups named {@code build} or {@code test}, groups that hold their own
 * {@code product.def} (nested products), hidden and {@code target} directories, and modules whose name ends in
 * {@code _test}.
 */
public final class ProductScanner {

    static final String PRODUCT_DEF = "product.def";
    static final String MODULE_DEF = "module.def";

    /**
     * A module of the product.
     *
     * @param group        the group directory name
     * @param directory    the module directory name
     * @param def          the parsed module.def
     */
    public record Module(String group, String directory, ModuleDef def) {

        /** The module's path relative to the product root, with forward slashes: {@code group/directory}. */
        public String relativePath() {
            return group + "/" + directory;
        }

        public String name() {
            return def.name();
        }
    }

    /**
     * The result of a scan.
     *
     * @param productName the name from product.def
     * @param modules     the modules, sorted by relative path
     * @param skipped     one line per skipped group or module, naming the reason
     */
    public record Scan(String productName, List<Module> modules, List<String> skipped) {

        public Scan {
            modules = List.copyOf(modules);
            skipped = List.copyOf(skipped);
        }
    }

    private ProductScanner() {
    }

    /**
     * Scans {@code productDir}.
     *
     * @throws IllegalArgumentException when there is no product.def, or two modules share a name
     * @throws IOException              when the tree cannot be read or a module.def cannot be parsed
     */
    public static Scan scan(Path productDir) throws IOException {
        Path productDef = productDir.resolve(PRODUCT_DEF);
        if (!Files.isRegularFile(productDef)) {
            throw new IllegalArgumentException("no " + PRODUCT_DEF + " in " + productDir);
        }
        String productName = CompRootStager.productName(productDef);

        List<Module> modules = new ArrayList<>();
        List<String> skipped = new ArrayList<>();
        for (Path group : subdirectories(productDir)) {
            String groupName = group.getFileName().toString();
            if (groupName.equals("build") || groupName.equals("test")) {
                skipped.add(groupName + "/: group '" + groupName + "' is reserved by generic_builder");
                continue;
            }
            if (Files.isRegularFile(group.resolve(PRODUCT_DEF))) {
                skipped.add(groupName + "/: nested product (has its own product.def)");
                continue;
            }
            for (Path moduleDir : subdirectories(group)) {
                String dirName = moduleDir.getFileName().toString();
                Path moduleDef = moduleDir.resolve(MODULE_DEF);
                if (!Files.isRegularFile(moduleDef)) {
                    continue;
                }
                ModuleDef def = ModuleDef.read(moduleDef);
                String rel = groupName + "/" + dirName;
                if (def.name().endsWith("_test") || dirName.endsWith("_test")) {
                    skipped.add(rel + ": test module (name ends in _test)");
                    continue;
                }
                modules.add(new Module(groupName, dirName, def));
            }
        }
        modules.sort((a, b) -> a.relativePath().compareTo(b.relativePath()));
        rejectDuplicateNames(modules);
        return new Scan(productName, modules, skipped);
    }

    /** The names of the scanned modules, sorted. */
    public static Set<String> moduleNames(List<Module> modules) {
        Set<String> names = new TreeSet<>();
        for (Module m : modules) {
            names.add(m.name());
        }
        return names;
    }

    private static void rejectDuplicateNames(List<Module> modules) {
        Map<String, String> seen = new TreeMap<>();
        for (Module m : modules) {
            String previous = seen.put(m.name(), m.relativePath());
            if (previous != null) {
                throw new IllegalArgumentException("module '" + m.name() + "' is in both " + previous
                        + " and " + m.relativePath() + ": module names must be unique in a product");
            }
        }
    }

    /** Non-hidden subdirectories, sorted by name; {@code target} is a build directory, not a group. */
    private static List<Path> subdirectories(Path dir) throws IOException {
        try (Stream<Path> entries = Files.list(dir)) {
            return entries
                    .filter(Files::isDirectory)
                    .filter(p -> !p.getFileName().toString().startsWith("."))
                    .filter(p -> !p.getFileName().toString().equals("target"))
                    .sorted()
                    .toList();
        }
    }
}
