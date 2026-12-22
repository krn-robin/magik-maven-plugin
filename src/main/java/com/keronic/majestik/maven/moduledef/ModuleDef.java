package com.keronic.majestik.maven.moduledef;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * A parsed {@code module.def}: the subset of SW's grammar that the engine's
 * {@code generic_builder.parse_module_def} reads.
 *
 * <pre>
 * name  version            header: first non-comment line
 *
 * section                  e.g. requires, description, defines_jar, ships_in_fat_jar
 *     body line ...
 * end
 * </pre>
 *
 * Section bodies are kept as trimmed, non-blank lines with {@code #} comments removed.
 * {@code description} keeps its text as-is apart from trimming.
 */
public record ModuleDef(String name, String version, Map<String, List<String>> sections) {

    public ModuleDef {
        sections = Collections.unmodifiableMap(new LinkedHashMap<>(sections));
    }

    public static ModuleDef read(Path moduleDef) throws IOException {
        // SW module.defs are ISO-8859-1 unless stated otherwise; ASCII content parses the same either way.
        return parse(Files.readString(moduleDef, StandardCharsets.ISO_8859_1));
    }

    public static ModuleDef parse(String text) {
        String name = null;
        String version = null;
        Map<String, List<String>> sections = new LinkedHashMap<>();
        String current = null;
        List<String> body = null;

        for (String raw : text.split("\\R")) {
            boolean inDescription = "description".equals(current);
            String line = (inDescription ? raw : stripComment(raw)).strip();
            if (line.isEmpty()) {
                continue;
            }
            if (name == null) {
                String[] fields = line.split("\\s+");
                name = fields[0];
                version = fields.length > 1 ? fields[1] : "1";
                continue;
            }
            if (current == null) {
                String[] tokens = line.split("\\s+");
                // One-liners, not block openers: a bare `hidden` and `language <token>` (see the engine's
                // module-def stanza sweep).
                if (tokens.length == 1 && tokens[0].equals("hidden")) {
                    sections.put("hidden", List.of());
                } else if (tokens.length == 2 && tokens[0].equals("language")) {
                    sections.put("language", List.of(tokens[1]));
                } else {
                    current = tokens[0];
                    body = new ArrayList<>();
                }
            } else if (line.equals("end")) {
                sections.put(current, List.copyOf(body));
                current = null;
                body = null;
            } else {
                body.add(line);
            }
        }
        if (name == null) {
            throw new IllegalArgumentException("module.def has no header line");
        }
        if (current != null) {
            throw new IllegalArgumentException("module.def section '" + current + "' has no 'end'");
        }
        return new ModuleDef(name, version, sections);
    }

    /** Module names from {@code requires}; the first token of each line (a version may follow). */
    public List<String> requires() {
        return section("requires").stream().map(l -> l.split("\\s+")[0]).toList();
    }

    /**
     * Test case classes named by the {@code test} stanza: every value of its {@code args} lines (munit's
     * {@code args <test_case>}, see ~/src/munit/munit/modules/magik_mock_test/module.def). Empty when there is no stanza.
     */
    public List<String> testCases() {
        List<String> out = new ArrayList<>();
        for (String line : section("test")) {
            String[] fields = line.split("\\s+");
            if (fields.length >= 2 && fields[0].equals("args")) {
                out.addAll(Arrays.asList(fields).subList(1, fields.length));
            }
        }
        return List.copyOf(out);
    }

    /** Output jar base name: first token of {@code defines_jar}, else the module name. */
    public String jarBase() {
        return section("defines_jar").stream().findFirst().map(l -> l.split("\\s+")[0]).orElse(name);
    }

    /** True unless {@code ships_in_fat_jar} says {@code false} (the engine's default is true). */
    public boolean shipsInFatJar() {
        return section("ships_in_fat_jar").stream().findFirst().map(v -> !v.equals("false")).orElse(true);
    }

    public List<String> section(String sectionName) {
        return sections.getOrDefault(sectionName, List.of());
    }

    public Optional<List<String>> optionalSection(String sectionName) {
        return Optional.ofNullable(sections.get(sectionName));
    }

    private static String stripComment(String line) {
        int hash = line.indexOf('#');
        return hash < 0 ? line : line.substring(0, hash);
    }
}
