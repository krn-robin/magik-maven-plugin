package com.keronic.majestik.maven.engine;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Checks a module's load list before the engine is launched, so a missing file is reported as a short list of
 * problems instead of an engine stack trace.
 *
 * <p>Grammar, as documented on {@code generic_builder} in the engine: {@code foo} is {@code foo.magik} (a name
 * without a dot gets {@code .magik}), {@code sub/} recurses into {@code sub/load_list.txt}, {@code sub/bar} is
 * {@code sub/bar.magik}, text from {@code #} is a comment, blank lines are skipped.
 *
 * <p>The builder reads the list at the module root ({@code <module>/load_list.txt}) and resolves each entry
 * relative to the directory of the list it appears in. So the usual root list {@code source/} leads to
 * {@code source/load_list.txt}, and its entries resolve under {@code source/}.
 */
public final class LoadList {

    /** Name of every load list, at the module root and in each subdirectory. */
    static final String LIST_NAME = "load_list.txt";
    private static final String SOURCE_DIR = "source";

    private LoadList() {}

    /** The load list is invalid: the message lists every problem, one per line. */
    public static final class LoadListException extends Exception {

        private static final long serialVersionUID = 1L;

        LoadListException(List<String> problems) {
            super("Invalid module load list:\n  " + String.join("\n  ", problems));
        }
    }

    /**
     * True when the module has neither a root {@code load_list.txt} nor a {@code source/load_list.txt}: a
     * source-less module, which the engine accepts (its jar comes from per-jar classes, not from {@code .magik} files).
     */
    public static boolean isSourceless(Path moduleDir) {
        Path root = moduleDir.toAbsolutePath().normalize();
        return !Files.isRegularFile(root.resolve(LIST_NAME))
                && !Files.isRegularFile(root.resolve(SOURCE_DIR).resolve(LIST_NAME));
    }

    /**
     * Returns the absolute {@code .magik} files named by {@code <moduleDir>/load_list.txt}, in list order, descending
     * into subdirectory lists. A source-less module (see {@link #isSourceless(Path)}) has none.
     *
     * @throws LoadListException listing every missing file or nested list, or the missing top-level list
     * @throws IOException if a list file exists but cannot be read
     */
    public static List<Path> sources(Path moduleDir) throws LoadListException, IOException {
        Path root = moduleDir.toAbsolutePath().normalize();
        Path top = root.resolve(LIST_NAME);
        if (!Files.isRegularFile(top)) {
            if (isSourceless(root)) {
                return List.of();
            }
            String hint = Files.isRegularFile(root.resolve(SOURCE_DIR).resolve(LIST_NAME))
                    ? " (source/load_list.txt exists, but the builder reads the list at the module root)"
                    : "";
            throw new LoadListException(List.of(LIST_NAME + " not found in " + root + hint));
        }
        List<Path> out = new ArrayList<>();
        List<String> problems = new ArrayList<>();
        walk(root, top, out, problems, new ArrayList<>());
        if (!problems.isEmpty()) {
            throw new LoadListException(problems);
        }
        return out;
    }

    /**
     * Fails with a {@link LoadListException} unless every file the load list names exists.
     *
     * @throws LoadListException as for {@link #sources(Path)}
     * @throws IOException as for {@link #sources(Path)}
     */
    public static void validate(Path moduleDir) throws LoadListException, IOException {
        sources(moduleDir);
    }

    /**
     * Walks one list file. {@code active} holds the lists on the current recursion path, to report a cycle instead
     * of recursing forever.
     */
    private static void walk(Path moduleDir, Path listFile, List<Path> out, List<String> problems,
            List<Path> active) throws IOException {
        Path dir = listFile.getParent();
        String listRel = moduleDir.relativize(listFile).toString();
        active.add(listFile);
        String[] lines = new String(Files.readAllBytes(listFile), StandardCharsets.UTF_8).split("\n", -1);
        for (int i = 0; i < lines.length; i++) {
            String entry = stripComment(lines[i]).strip();
            if (entry.isEmpty()) {
                continue;
            }
            String where = listRel + ":" + (i + 1) + ": " + entry + " -> ";
            if (entry.endsWith("/")) {
                Path subList = dir.resolve(entry.substring(0, entry.length() - 1)).resolve(LIST_NAME).normalize();
                String subRel = moduleDir.relativize(subList).toString();
                if (!Files.isRegularFile(subList)) {
                    problems.add(where + subRel + " not found");
                } else if (active.contains(subList)) {
                    problems.add(where + subRel + " is already being read (cycle)");
                } else {
                    walk(moduleDir, subList, out, problems, active);
                }
            } else {
                String fileName = entry.indexOf('.') < 0 ? entry + ".magik" : entry;
                Path file = dir.resolve(fileName).normalize();
                String fileRel = moduleDir.relativize(file).toString();
                if (Files.isRegularFile(file)) {
                    out.add(file);
                } else {
                    problems.add(where + fileRel + " not found");
                }
            }
        }
        active.remove(active.size() - 1);
    }

    private static String stripComment(String line) {
        int hash = line.indexOf('#');
        return hash < 0 ? line : line.substring(0, hash);
    }
}
