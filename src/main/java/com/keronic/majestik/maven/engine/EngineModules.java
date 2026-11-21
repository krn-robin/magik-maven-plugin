package com.keronic.majestik.maven.engine;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Collections;
import java.util.TreeSet;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Reads the list of Magik modules that the engine jar provides (decision 0003, rule 1). The engine
 * ships a {@value #ENTRY} file: tab-separated rows whose first column is the module name.
 */
public final class EngineModules {

    static final String ENTRY = "module_manifest.txt";

    private EngineModules() {
    }

    /**
     * The module names provided by {@code majestikJar}, sorted and unmodifiable.
     *
     * @throws IOException if the jar cannot be read or has no {@value #ENTRY} entry
     */
    public static Set<String> providedModules(Path majestikJar) throws IOException {
        try (ZipFile zip = new ZipFile(majestikJar.toFile())) {
            ZipEntry entry = zip.getEntry(ENTRY);
            if (entry == null) {
                throw new IOException("no " + ENTRY + " in " + majestikJar.getFileName()
                        + ": not an engine jar, or the engine release is too old");
            }
            try (InputStream in = zip.getInputStream(entry)) {
                return parse(new String(in.readAllBytes(), StandardCharsets.UTF_8));
            }
        }
    }

    /** Parses manifest text: first tab-separated column of each non-blank, non-comment line. */
    static Set<String> parse(String text) {
        Set<String> names = new TreeSet<>();
        for (String raw : text.split("\\R")) {
            String line = raw.strip();
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            String name = line.split("\t", -1)[0].strip();
            if (!name.isEmpty()) {
                names.add(name);
            }
        }
        return Collections.unmodifiableSet(names);
    }
}
