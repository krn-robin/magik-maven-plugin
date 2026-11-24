package com.keronic.majestik.maven.engine;

import static java.nio.charset.StandardCharsets.UTF_8;
import static java.nio.file.StandardCopyOption.REPLACE_EXISTING;

import com.keronic.majestik.maven.moduledef.ModuleDef;
import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Optional;

/**
 * Builds the fake comp_root that the engine's {@code generic_builder.discover_modules()} expects:
 * {@code <compRoot>/<product>/product.def} plus {@code <compRoot>/<product>/<group>/<module>/}, where
 * {@code <module>} is the name from {@code module.def}. See docs/architecture.md#comp_root-staging.
 */
public final class CompRootStager {

    /** A module staged into a comp_root. {@code moduleRoot} is the staged copy, not the source directory. */
    public record StagedModule(Path compRoot, Path moduleRoot, String product, String group, String moduleName) {}

    private static final String PRODUCT_DEF = "product.def";
    private static final String MODULE_DEF = "module.def";
    private static final String POM = "pom.xml";
    /** Written by the invoker while an IT build runs; never part of the SW module. */
    private static final String BUILD_LOG = "build.log";
    private static final String TARGET = "target";

    private CompRootStager() {}

    /** The nearest {@code product.def} in a proper ancestor of {@code moduleDir}. */
    public static Optional<Path> findProductDef(Path moduleDir) {
        for (Path dir = moduleDir.toAbsolutePath().normalize().getParent(); dir != null; dir = dir.getParent()) {
            Path candidate = dir.resolve(PRODUCT_DEF);
            if (Files.isRegularFile(candidate)) {
                return Optional.of(candidate);
            }
        }
        return Optional.empty();
    }

    /** First whitespace-separated token of the first non-blank, non-comment line. */
    public static String productName(Path productDef) throws IOException {
        for (String raw : Files.readAllLines(productDef, UTF_8)) {
            String line = raw.strip();
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            return line.split("\\s+")[0];
        }
        throw new IllegalArgumentException("product.def has no product name: " + productDef);
    }

    /**
     * Stages {@code moduleDir} as {@code <compRoot>/<product>/<group>/<def.name()>}, writing
     * {@code <compRoot>/<product>/product.def} from {@code productDef} or a generated default.
     * Any existing destination directory is replaced.
     */
    public static StagedModule stage(Path moduleDir, ModuleDef def, String product, String group, Path compRoot,
            Optional<Path> productDef) throws IOException {
        return stage(moduleDir, def, product, group, compRoot, productDef, false);
    }

    /**
     * As {@link #stage(Path, ModuleDef, String, String, Path, Optional)}. A {@code testModule} may end in {@code _test}:
     * the test compile driver reads its sources from the group directory, so the builder's discovery skip does not apply.
     */
    public static StagedModule stage(Path moduleDir, ModuleDef def, String product, String group, Path compRoot,
            Optional<Path> productDef, boolean testModule) throws IOException {
        validate(moduleDir, def, product, group, testModule);
        Path src = moduleDir.toAbsolutePath().normalize();
        Path root = compRoot.toAbsolutePath().normalize();

        Path productDir = root.resolve(product);
        Files.createDirectories(productDir);
        Path productDefTarget = productDir.resolve(PRODUCT_DEF);
        if (productDef.isPresent()) {
            Files.copy(productDef.get(), productDefTarget, REPLACE_EXISTING);
        } else {
            Files.writeString(productDefTarget, product + " layered_product\n", UTF_8);
        }

        Path dest = productDir.resolve(group).resolve(def.name());
        deleteRecursively(dest);
        Files.createDirectories(dest.getParent());
        copyTree(src, dest, root);

        return new StagedModule(root, dest, product, group, def.name());
    }

    private static void validate(Path moduleDir, ModuleDef def, String product, String group, boolean testModule) {
        if (group == null || group.isBlank() || hasSeparator(group)) {
            throw new IllegalArgumentException("invalid group '" + group + "'");
        }
        if ("build".equals(group) || "test".equals(group)) {
            throw new IllegalArgumentException("group '" + group
                    + "' is reserved: generic_builder skips the build and test groups; use another group");
        }
        if (product == null || product.isBlank() || hasSeparator(product)) {
            throw new IllegalArgumentException("invalid product '" + product + "'");
        }
        String name = def.name();
        if (name.isBlank() || hasSeparator(name) || name.equals(".") || name.equals("..")) {
            throw new IllegalArgumentException("invalid module name '" + name + "'");
        }
        if (!testModule && name.endsWith("_test")) {
            throw new IllegalArgumentException("module '" + name
                    + "' ends in _test: generic_builder skips _test modules; rename it");
        }
        if (def.shipsInFatJar()) {
            throw new IllegalArgumentException("module '" + name
                    + "' ships in the fat jar and cannot be compiled here; add this to module.def:\n"
                    + "ships_in_fat_jar\n\tfalse\nend");
        }
        if (!Files.isRegularFile(moduleDir.resolve(MODULE_DEF))) {
            throw new IllegalArgumentException("no " + MODULE_DEF + " in " + moduleDir);
        }
    }

    private static boolean hasSeparator(String s) {
        return s.indexOf('/') >= 0 || s.indexOf('\\') >= 0;
    }

    private static void deleteRecursively(Path dir) throws IOException {
        if (!Files.exists(dir, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        Files.walkFileTree(dir, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                Files.delete(file);
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult postVisitDirectory(Path d, IOException exc) throws IOException {
                if (exc != null) {
                    throw exc;
                }
                Files.delete(d);
                return FileVisitResult.CONTINUE;
            }
        });
    }

    private static void copyTree(Path src, Path dest, Path compRoot) throws IOException {
        Files.walkFileTree(src, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) throws IOException {
                if (dir.equals(src)) {
                    Files.createDirectories(dest);
                    return FileVisitResult.CONTINUE;
                }
                if (dir.equals(compRoot) || isExcluded(src, dir, true)) {
                    return FileVisitResult.SKIP_SUBTREE;
                }
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                if (isExcluded(src, file, false)) {
                    return FileVisitResult.CONTINUE;
                }
                Path target = dest.resolve(src.relativize(file));
                Files.createDirectories(target.getParent());
                Files.copy(file, target, REPLACE_EXISTING);
                return FileVisitResult.CONTINUE;
            }
        });
    }

    /**
     * Whether staging leaves out {@code path}, a file or directory inside the module directory {@code src}:
     * dot-named entries, a top-level {@code target} directory, and top-level {@code pom.xml} and {@code build.log}
     * files. Shared by {@link #stage} and {@link com.keronic.majestik.maven.engine.BuildStamp}, so the stamp only
     * fingerprints what is actually staged. The comp_root directory itself is not covered here.
     */
    public static boolean isExcluded(Path src, Path path, boolean directory) {
        if (isDotName(path)) {
            return true;
        }
        if (directory) {
            return isTopLevelTarget(src, path);
        }
        Path rel = src.relativize(path);
        return rel.getNameCount() == 1 && isTopLevelExcluded(rel.toString());
    }

    private static boolean isTopLevelExcluded(String name) {
        return POM.equals(name) || BUILD_LOG.equals(name);
    }

    private static boolean isDotName(Path p) {
        Path name = p.getFileName();
        return name != null && name.toString().startsWith(".");
    }

    private static boolean isTopLevelTarget(Path src, Path dir) {
        Path name = dir.getFileName();
        return name != null && TARGET.equals(name.toString()) && src.equals(dir.getParent());
    }
}
