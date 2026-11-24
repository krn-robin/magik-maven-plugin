package com.keronic.majestik.maven.engine;

import static java.nio.charset.StandardCharsets.UTF_8;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Reads the transient-class prefix of a Majestik jar from its {@code compiledBootstrap.list}. Each module jar lists its
 * transients as {@code # rt-transient magik.<package>.<module>__<name>__<n>}; the prefix {@code magik.<package>.<module>__}
 * is what {@code compiled_module_runner.run_transients} takes. Reading it from the jar avoids guessing the package.
 */
public final class CompiledBootstrap {

    static final String ENTRY = "compiledBootstrap.list";
    static final String TRANSIENT_PREFIX = "# rt-transient ";
    private static final String NAME_SEPARATOR = "__";

    private CompiledBootstrap() {}

    /**
     * The common prefix of every transient in {@code jar}, ending in {@code __}.
     *
     * @throws IllegalStateException when the jar has no transients or they do not share one prefix
     * @throws IOException when the jar cannot be read
     */
    public static String transientPrefix(Path jar) throws IOException {
        try (ZipFile zip = new ZipFile(jar.toFile())) {
            ZipEntry entry = zip.getEntry(ENTRY);
            if (entry == null) {
                throw new IllegalStateException(jar.getFileName() + " has no " + ENTRY + "; not a Majestik module jar");
            }
            try (var in = zip.getInputStream(entry)) {
                return prefixOf(new String(in.readAllBytes(), UTF_8), jar.getFileName().toString());
            }
        }
    }

    /** The prefix of the transients listed in {@code text}; see {@link #transientPrefix(Path)}. */
    static String prefixOf(String text, String jarName) {
        List<String> names = new ArrayList<>();
        for (String raw : text.split("\\R")) {
            String line = raw.strip();
            if (line.startsWith(TRANSIENT_PREFIX)) {
                names.add(line.substring(TRANSIENT_PREFIX.length()).strip());
            }
        }
        if (names.isEmpty()) {
            throw new IllegalStateException(jarName + " lists no transients in " + ENTRY);
        }
        int cut = names.get(0).indexOf(NAME_SEPARATOR);
        if (cut < 0) {
            throw new IllegalStateException(jarName + ": transient " + names.get(0) + " has no '__' separator");
        }
        String prefix = names.get(0).substring(0, cut + NAME_SEPARATOR.length());
        for (String name : names) {
            if (!name.startsWith(prefix)) {
                throw new IllegalStateException(jarName + " lists transients with different prefixes: "
                        + prefix + " and " + name);
            }
        }
        return prefix;
    }
}
