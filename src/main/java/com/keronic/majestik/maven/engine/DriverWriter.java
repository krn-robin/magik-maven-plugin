package com.keronic.majestik.maven.engine;

import static java.nio.charset.StandardCharsets.ISO_8859_1;
import static java.nio.charset.StandardCharsets.UTF_8;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Renders {@code driver.magik.tmpl} into the Magik driver that the forked engine JVM runs. */
public final class DriverWriter {

    static final String TEMPLATE = "/com/keronic/majestik/maven/engine/driver.magik.tmpl";

    private static final Pattern PLACEHOLDER = Pattern.compile("\\$\\{(builderPath|compRoot|libsDir|moduleName)\\}");
    private static final Pattern MODULE_NAME = Pattern.compile("[A-Za-z0-9_]+");

    private DriverWriter() {}

    /** Renders the template; placeholders are substituted in one pass, so values are never re-scanned. */
    public static String render(Path builder, Path compRoot, Path libsDir, String moduleName) {
        Objects.requireNonNull(moduleName, "moduleName");
        if (!MODULE_NAME.matcher(moduleName).matches()) {
            throw new IllegalArgumentException("module name must match [A-Za-z0-9_]+: '" + moduleName + "'");
        }
        Map<String, String> values = Map.of(
                "builderPath", pathValue("builder", builder),
                "compRoot", pathValue("compRoot", compRoot),
                "libsDir", pathValue("libsDir", libsDir),
                "moduleName", moduleName);

        Matcher m = PLACEHOLDER.matcher(template());
        StringBuilder out = new StringBuilder();
        while (m.find()) {
            m.appendReplacement(out, Matcher.quoteReplacement(values.get(m.group(1))));
        }
        m.appendTail(out);
        return out.toString();
    }

    /** Renders the driver and writes it as ISO-8859-1 (the template declares {@code iso8859_1}). */
    public static Path write(Path driverFile, Path builder, Path compRoot, Path libsDir, String moduleName)
            throws IOException {
        String text = render(builder, compRoot, libsDir, moduleName);
        Path parent = driverFile.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Files.writeString(driverFile, text, ISO_8859_1);
        return driverFile;
    }

    private static String pathValue(String what, Path p) {
        Objects.requireNonNull(p, what);
        String value = p.toAbsolutePath().normalize().toString().replace('\\', '/');
        checkLiteral(what, value);
        return value;
    }

    private static void checkLiteral(String what, String value) {
        if (value.indexOf('"') >= 0 || value.indexOf('\n') >= 0 || value.indexOf('\r') >= 0) {
            throw new IllegalArgumentException(what + " must not contain a quote or newline: " + value);
        }
    }

    private static String template() {
        try (InputStream in = DriverWriter.class.getResourceAsStream(TEMPLATE)) {
            if (in == null) {
                throw new IllegalStateException("missing classpath resource " + TEMPLATE);
            }
            return new String(in.readAllBytes(), UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("cannot read " + TEMPLATE, e);
        }
    }
}
