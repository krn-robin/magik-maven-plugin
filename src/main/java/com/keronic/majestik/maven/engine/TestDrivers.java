package com.keronic.majestik.maven.engine;

import static java.nio.charset.StandardCharsets.ISO_8859_1;
import static java.nio.charset.StandardCharsets.UTF_8;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Renders the two Magik drivers of a {@code *_test} module: the compile driver ({@code test-compile-driver.magik.tmpl})
 * and the test run driver ({@code test-run-driver.magik.tmpl}). Both are fixed by the plugin, like {@link DriverWriter}'s.
 */
public final class TestDrivers {

    static final String COMPILE_TEMPLATE = "/com/keronic/majestik/maven/engine/test-compile-driver.magik.tmpl";
    static final String RUN_TEMPLATE = "/com/keronic/majestik/maven/engine/test-run-driver.magik.tmpl";

    private static final Pattern PLACEHOLDER = Pattern.compile("\\$\\{([A-Za-z]+)\\}");
    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_]+");
    private static final String PRELOAD_LINE = "\tsw:sw_module_manager.load_module(:%s)";
    private static final String SUITE_LINE = "\t%s.new(_unset).suite().run(result)";

    private TestDrivers() {}

    /**
     * The compile driver for {@code moduleName}: builds its sources from {@code modulesDir} (the group directory of the
     * staged comp_root) into {@code libsDir/<jarBase>.jar}, after loading each of {@code preloadModules}.
     */
    public static String renderCompile(Path builder, Path modulesDir, Path libsDir, String moduleName, String jarBase,
            List<String> preloadModules) {
        checkName(moduleName);
        checkName(jarBase);
        Map<String, String> values = Map.of(
                "builderPath", pathValue("builder", builder),
                "modulesDir", pathValue("modulesDir", modulesDir),
                "libsDir", pathValue("libsDir", libsDir),
                "moduleName", moduleName,
                "jarBase", jarBase,
                "preloads", preloads(preloadModules));
        return substitute(template(COMPILE_TEMPLATE), values);
    }

    /**
     * The run driver for the test module {@code moduleName}: starts munit ({@code munitPrefix}), loads each of
     * {@code preloadModules}, runs the test module's transients ({@code testPrefix}) and then each test case class.
     */
    public static String renderRun(String moduleName, List<String> preloadModules, List<String> testCases,
            String munitPrefix, String testPrefix) {
        checkName(moduleName);
        if (testCases.isEmpty()) {
            throw new IllegalArgumentException("no test cases to run for " + moduleName);
        }
        StringBuilder suites = new StringBuilder();
        for (String testCase : testCases) {
            checkName(testCase);
            suites.append(SUITE_LINE.formatted(testCase)).append('\n');
        }
        Map<String, String> values = Map.of(
                "moduleName", moduleName,
                "munitPrefix", prefixValue("munitPrefix", munitPrefix),
                "testPrefix", prefixValue("testPrefix", testPrefix),
                "preloads", preloads(preloadModules),
                "suites", suites.toString());
        return substitute(template(RUN_TEMPLATE), values);
    }

    /** Writes the compile driver as ISO-8859-1, the encoding the template declares. */
    public static Path writeCompile(Path driverFile, Path builder, Path modulesDir, Path libsDir, String moduleName,
            String jarBase, List<String> preloadModules) throws IOException {
        return write(driverFile, renderCompile(builder, modulesDir, libsDir, moduleName, jarBase, preloadModules));
    }

    /** Writes the run driver as ISO-8859-1. */
    public static Path writeRun(Path driverFile, String moduleName, List<String> preloadModules,
            List<String> testCases, String munitPrefix, String testPrefix) throws IOException {
        return write(driverFile, renderRun(moduleName, preloadModules, testCases, munitPrefix, testPrefix));
    }

    private static Path write(Path driverFile, String text) throws IOException {
        Path parent = driverFile.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Files.writeString(driverFile, text, ISO_8859_1);
        return driverFile;
    }

    private static String preloads(List<String> modules) {
        StringBuilder b = new StringBuilder();
        for (String module : modules) {
            checkName(module);
            if (!b.isEmpty()) {
                b.append('\n');
            }
            b.append(PRELOAD_LINE.formatted(module));
        }
        return b.toString();
    }

    /** One pass over the template, so substituted values are never re-scanned; unknown placeholders fail. */
    static String substitute(String template, Map<String, String> values) {
        Matcher m = PLACEHOLDER.matcher(template);
        StringBuilder out = new StringBuilder();
        while (m.find()) {
            String key = m.group(1);
            if (!values.containsKey(key)) {
                throw new IllegalStateException("driver template has no value for ${" + key + "}");
            }
            m.appendReplacement(out, Matcher.quoteReplacement(values.get(key)));
        }
        m.appendTail(out);
        return out.toString();
    }

    private static void checkName(String name) {
        Objects.requireNonNull(name, "name");
        if (!NAME.matcher(name).matches()) {
            throw new IllegalArgumentException("name must match [A-Za-z0-9_]+: '" + name + "'");
        }
    }

    private static String prefixValue(String what, String prefix) {
        Objects.requireNonNull(prefix, what);
        if (!prefix.matches("[A-Za-z0-9_.]+__")) {
            throw new IllegalArgumentException(what + " must look like magik.<pkg>.<module>__: '" + prefix + "'");
        }
        return prefix;
    }

    private static String pathValue(String what, Path p) {
        Objects.requireNonNull(p, what);
        String value = p.toAbsolutePath().normalize().toString().replace('\\', '/');
        if (value.indexOf('"') >= 0 || value.indexOf('\n') >= 0 || value.indexOf('\r') >= 0) {
            throw new IllegalArgumentException(what + " must not contain a quote or newline: " + value);
        }
        return value;
    }

    private static String template(String resource) {
        try (InputStream in = TestDrivers.class.getResourceAsStream(resource)) {
            if (in == null) {
                throw new IllegalStateException("missing classpath resource " + resource);
            }
            return new String(in.readAllBytes(), UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("cannot read " + resource, e);
        }
    }
}
