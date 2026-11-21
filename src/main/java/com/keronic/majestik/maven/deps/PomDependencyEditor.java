package com.keronic.majestik.maven.deps;

import com.keronic.majestik.maven.deps.PomScanner.Element;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/**
 * Formatting-preserving editor for the Magik-module entries of a pom's project-level {@code <dependencies>}
 * (decisions 0004 and 0006). A "Magik dependency" is a {@code <dependency>} whose {@code <type>} is
 * {@code magik-module}. Everything outside the edited elements is kept byte-identical: the pom is edited as
 * text, never re-serialised.
 */
public final class PomDependencyEditor {

    static final String MAGIK_TYPE = "magik-module";
    private static final String DEFAULT_UNIT = "  ";
    /** Dependency indentation when the pom gives no dependency to copy: 4 spaces deeper than the dependencies element. */
    private static final String FALLBACK_STEP = "    ";

    private PomDependencyEditor() {
    }

    /** The project-level Magik dependencies, in document order. Version is null when absent. */
    public static List<Coordinate> readMagikDependencies(String pom) {
        Element project = project(PomScanner.parse(pom));
        List<Coordinate> result = new ArrayList<>();
        for (Element dependency : magikDependencies(project)) {
            result.add(coordinate(dependency));
        }
        return result;
    }

    /** True when the pom's project-level Magik dependencies equal {@code wanted}, in order, versions exact. */
    public static boolean inSync(String pom, List<Coordinate> wanted) {
        return readMagikDependencies(pom).equals(wanted);
    }

    /**
     * Returns the pom with its project-level Magik dependencies equal to {@code wanted} (in that order).
     * Kept dependencies keep their text, unwanted ones are removed, moved ones are re-inserted, and new ones
     * are added after the last dependency.
     */
    public static String syncMagikDependencies(String pom, List<Coordinate> wanted) {
        List<Coordinate> want = List.copyOf(wanted);
        Element project = project(PomScanner.parse(pom));
        Element deps = firstChild(project, "dependencies");
        if (deps == null && want.isEmpty()) {
            return pom;
        }
        String nl = pom.contains("\r\n") ? "\r\n" : "\n";
        String unit = indentUnit(pom, project);
        String projectIndent = childIndent(pom, project, indentOfOrEmpty(pom, project) + unit);
        String depsIndent = deps != null && blankBefore(pom, deps.start) ? indentOfOrEmpty(pom, deps) : projectIndent;

        List<Element> all = deps == null ? List.of() : children(deps, "dependency");
        List<Element> magik = new ArrayList<>();
        List<Coordinate> have = new ArrayList<>();
        for (Element dependency : all) {
            if (isMagik(dependency)) {
                magik.add(dependency);
                have.add(coordinate(dependency));
            }
        }

        // Match existing Magik dependencies to wanted ones: exact coordinates first, then same g:a (version edit).
        int[] elemOf = filled(want.size());
        int[] wantOf = filled(magik.size());
        assign(have, want, elemOf, wantOf, true);
        assign(have, want, elemOf, wantOf, false);
        boolean[] anchored = longestIncreasing(wantOf);
        boolean anyAnchored = false;
        for (boolean b : anchored) {
            anyAnchored |= b;
        }

        String depIndent;
        if (!magik.isEmpty() && blankBefore(pom, magik.get(0).start)) {
            depIndent = indentOfOrEmpty(pom, magik.get(0));
        } else if (!all.isEmpty() && blankBefore(pom, all.get(0).start)) {
            depIndent = indentOfOrEmpty(pom, all.get(0));
        } else {
            depIndent = depsIndent + FALLBACK_STEP;
        }

        List<Edit> edits = new ArrayList<>();
        for (int i = 0; i < magik.size(); i++) {
            if (anchored[i]) {
                edits.addAll(versionEdits(pom, magik.get(i), want.get(wantOf[i]), depIndent, unit, nl));
            } else {
                edits.add(removeEdit(pom, magik.get(i)));
            }
        }

        String[] bodies = new String[want.size()];
        List<Integer> pending = new ArrayList<>();
        for (int j = 0; j < want.size(); j++) {
            if (elemOf[j] >= 0 && anchored[elemOf[j]]) {
                continue;
            }
            pending.add(j);
            if (elemOf[j] >= 0) {
                Element moved = magik.get(elemOf[j]);
                bodies[j] = bodyWith(pom, moved, versionEdits(pom, moved, want.get(j), depIndent, unit, nl));
            } else {
                bodies[j] = renderDep(want.get(j), depIndent, unit, nl);
            }
        }

        Map<Integer, StringBuilder> inserts = new TreeMap<>();
        if (!pending.isEmpty() && !anyAnchored) {
            StringBuilder items = new StringBuilder();
            for (int j : pending) {
                if (items.length() > 0) {
                    items.append(nl);
                }
                items.append(depIndent).append(bodies[j]);
            }
            String block = items.toString();
            if (!magik.isEmpty()) {
                Element first = magik.get(0);
                String tail = isLineBlock(pom, first) ? nl : nl + depIndent;
                add(inserts, blockStart(pom, first), block + tail);
            } else if (!all.isEmpty()) {
                Element last = all.get(all.size() - 1);
                if (isLineBlock(pom, last)) {
                    add(inserts, blockEnd(pom, last), block + nl);
                } else {
                    add(inserts, last.end, nl + block);
                }
            } else if (deps != null && deps.selfClosing) {
                edits.add(new Edit(deps.start, deps.end,
                        "<dependencies>" + nl + block + nl + depsIndent + "</dependencies>"));
            } else if (deps != null) {
                if (blankBefore(pom, deps.closeStart)) {
                    add(inserts, lineStart(pom, deps.closeStart), block + nl);
                } else {
                    add(inserts, deps.closeStart, nl + block + nl + depsIndent);
                }
            } else {
                String core = "<dependencies>" + nl + block + nl + projectIndent + "</dependencies>";
                Element build = firstChild(project, "build");
                int at = build != null ? build.start : project.closeStart;
                if (blankBefore(pom, at)) {
                    add(inserts, lineStart(pom, at), projectIndent + core + nl);
                } else {
                    add(inserts, at, core + nl + projectIndent);
                }
            }
        } else {
            for (int j : pending) {
                int prev = -1;
                int next = -1;
                for (int i = 0; i < magik.size(); i++) {
                    if (!anchored[i]) {
                        continue;
                    }
                    int wj = wantOf[i];
                    if (wj < j && (prev < 0 || wj > wantOf[prev])) {
                        prev = i;
                    }
                    if (wj > j && (next < 0 || wj < wantOf[next])) {
                        next = i;
                    }
                }
                if (next < 0) {
                    // After every anchor: append after the last dependency of any kind.
                    insertAfter(pom, all.get(all.size() - 1), depIndent, bodies[j], nl, inserts);
                } else if (prev >= 0) {
                    insertAfter(pom, magik.get(prev), depIndent, bodies[j], nl, inserts);
                } else {
                    insertBefore(pom, magik.get(next), depIndent, bodies[j], nl, inserts);
                }
            }
        }
        for (Map.Entry<Integer, StringBuilder> insert : inserts.entrySet()) {
            edits.add(new Edit(insert.getKey(), insert.getKey(), insert.getValue().toString()));
        }
        return applyEdits(pom, edits);
    }

    // ---- matching and ordering -------------------------------------------------------------------

    private static void assign(List<Coordinate> have, List<Coordinate> want, int[] elemOf, int[] wantOf,
                               boolean exact) {
        for (int j = 0; j < want.size(); j++) {
            if (elemOf[j] >= 0) {
                continue;
            }
            Coordinate wanted = want.get(j);
            for (int i = 0; i < have.size(); i++) {
                if (wantOf[i] >= 0) {
                    continue;
                }
                Coordinate existing = have.get(i);
                boolean hit = exact
                        ? existing.equals(wanted)
                        : existing.groupId().equals(wanted.groupId())
                                && existing.artifactId().equals(wanted.artifactId());
                if (hit) {
                    elemOf[j] = i;
                    wantOf[i] = j;
                    break;
                }
            }
        }
    }

    /** Marks the existing dependencies that can stay in place: a longest run with increasing wanted index. */
    private static boolean[] longestIncreasing(int[] wantOf) {
        List<Integer> matched = new ArrayList<>();
        for (int i = 0; i < wantOf.length; i++) {
            if (wantOf[i] >= 0) {
                matched.add(i);
            }
        }
        int k = matched.size();
        int[] len = new int[k];
        int[] prev = new int[k];
        int best = -1;
        for (int a = 0; a < k; a++) {
            len[a] = 1;
            prev[a] = -1;
            for (int b = 0; b < a; b++) {
                if (wantOf[matched.get(b)] < wantOf[matched.get(a)] && len[b] + 1 > len[a]) {
                    len[a] = len[b] + 1;
                    prev[a] = b;
                }
            }
            if (best < 0 || len[a] > len[best]) {
                best = a;
            }
        }
        boolean[] keep = new boolean[wantOf.length];
        for (int a = best; a >= 0; a = prev[a]) {
            keep[matched.get(a)] = true;
        }
        return keep;
    }

    // ---- item text -------------------------------------------------------------------------------

    private static String renderDep(Coordinate c, String depIndent, String unit, String nl) {
        String ci = depIndent + unit;
        StringBuilder b = new StringBuilder("<dependency>");
        b.append(nl).append(ci).append("<groupId>").append(c.groupId()).append("</groupId>");
        b.append(nl).append(ci).append("<artifactId>").append(c.artifactId()).append("</artifactId>");
        if (c.version() != null) {
            b.append(nl).append(ci).append("<version>").append(c.version()).append("</version>");
        }
        b.append(nl).append(ci).append("<type>").append(MAGIK_TYPE).append("</type>");
        b.append(nl).append(depIndent).append("</dependency>");
        return b.toString();
    }

    /** Edits that bring an existing dependency's version to {@code want}; empty when it already matches. */
    private static List<Edit> versionEdits(String s, Element dependency, Coordinate want, String depIndent,
                                           String unit, String nl) {
        String wantVersion = want.version();
        if (Objects.equals(versionOf(dependency), wantVersion)) {
            return List.of();
        }
        Element version = firstChild(dependency, "version");
        if (wantVersion == null) {
            return List.of(removeEdit(s, version));
        }
        if (version == null) {
            String ci = childIndent(s, dependency, depIndent + unit);
            return List.of(childInsertEdit(s, dependency, firstChild(dependency, "type"), ci,
                    "<version>" + wantVersion + "</version>", nl));
        }
        if (version.selfClosing) {
            return List.of(new Edit(version.start, version.end, "<version>" + wantVersion + "</version>"));
        }
        return List.of(new Edit(version.contentStart, version.closeStart, wantVersion));
    }

    private static Edit childInsertEdit(String s, Element parent, Element before, String ci, String xml,
                                        String nl) {
        if (before != null) {
            if (blankBefore(s, before.start)) {
                int at = lineStart(s, before.start);
                return new Edit(at, at, ci + xml + nl);
            }
            return new Edit(before.start, before.start, xml + " ");
        }
        if (blankBefore(s, parent.closeStart)) {
            int at = lineStart(s, parent.closeStart);
            return new Edit(at, at, ci + xml + nl);
        }
        return new Edit(parent.closeStart, parent.closeStart, xml);
    }

    private static void insertAfter(String s, Element e, String depIndent, String body, String nl,
                                    Map<Integer, StringBuilder> inserts) {
        if (isLineBlock(s, e)) {
            add(inserts, blockEnd(s, e), depIndent + body + nl);
        } else {
            add(inserts, e.end, nl + depIndent + body);
        }
    }

    private static void insertBefore(String s, Element e, String depIndent, String body, String nl,
                                     Map<Integer, StringBuilder> inserts) {
        if (isLineBlock(s, e)) {
            add(inserts, lineStart(s, e.start), depIndent + body + nl);
        } else {
            add(inserts, e.start, body + nl + depIndent);
        }
    }

    private static void add(Map<Integer, StringBuilder> inserts, int at, String text) {
        inserts.computeIfAbsent(at, k -> new StringBuilder()).append(text);
    }

    // ---- text edits ------------------------------------------------------------------------------

    /** An edit replacing {@code [start, end)} with {@code text}. Insertions have start == end. */
    private record Edit(int start, int end, String text) {
    }

    private static String applyEdits(String s, List<Edit> edits) {
        List<Edit> sorted = new ArrayList<>(edits);
        sorted.sort(Comparator.comparingInt(Edit::start).thenComparingInt(Edit::end));
        StringBuilder out = new StringBuilder(s.length() + 256);
        int cursor = 0;
        for (Edit e : sorted) {
            if (e.start() < cursor) {
                throw new IllegalStateException("overlapping edits in pom at offset " + e.start());
            }
            out.append(s, cursor, e.start()).append(e.text());
            cursor = e.end();
        }
        return out.append(s, cursor, s.length()).toString();
    }

    /** The text of {@code e} with the given edits (absolute offsets inside {@code e}) applied. */
    private static String bodyWith(String s, Element e, List<Edit> edits) {
        List<Edit> sorted = new ArrayList<>(edits);
        sorted.sort(Comparator.comparingInt(Edit::start).thenComparingInt(Edit::end));
        StringBuilder out = new StringBuilder();
        int cursor = e.start;
        for (Edit x : sorted) {
            out.append(s, cursor, x.start()).append(x.text());
            cursor = x.end();
        }
        return out.append(s, cursor, e.end).toString();
    }

    /** Removes the element's whole line(s) when it occupies them alone, else just the element. */
    private static Edit removeEdit(String s, Element e) {
        if (isLineBlock(s, e)) {
            return new Edit(lineStart(s, e.start), afterNewline(s, e.end), "");
        }
        return new Edit(e.start, e.end, "");
    }

    // ---- text geometry ---------------------------------------------------------------------------

    private static int lineStart(String s, int offset) {
        return s.lastIndexOf('\n', offset - 1) + 1;
    }

    /** True when only spaces or tabs precede {@code offset} on its line. */
    private static boolean blankBefore(String s, int offset) {
        for (int k = lineStart(s, offset); k < offset; k++) {
            char c = s.charAt(k);
            if (c != ' ' && c != '\t') {
                return false;
            }
        }
        return true;
    }

    /** Offset after the newline that ends the line, when only blanks follow {@code offset}; else -1. */
    private static int afterNewline(String s, int offset) {
        for (int k = offset; k < s.length(); k++) {
            char c = s.charAt(k);
            if (c == '\n') {
                return k + 1;
            }
            if (c != ' ' && c != '\t' && c != '\r') {
                return -1;
            }
        }
        return -1;
    }

    /** True when the element is alone on its line(s): nothing but blanks before it and after it. */
    private static boolean isLineBlock(String s, Element e) {
        return blankBefore(s, e.start) && afterNewline(s, e.end) >= 0;
    }

    private static int blockStart(String s, Element e) {
        return isLineBlock(s, e) ? lineStart(s, e.start) : e.start;
    }

    private static int blockEnd(String s, Element e) {
        return isLineBlock(s, e) ? afterNewline(s, e.end) : e.end;
    }

    private static String indentOfOrEmpty(String s, Element e) {
        return blankBefore(s, e.start) ? s.substring(lineStart(s, e.start), e.start) : "";
    }

    /** Indentation of the first child element when it starts its own line, else {@code fallback}. */
    private static String childIndent(String s, Element parent, String fallback) {
        if (parent.children.isEmpty()) {
            return fallback;
        }
        Element first = parent.children.get(0);
        if (blankBefore(s, first.start)) {
            return indentOfOrEmpty(s, first);
        }
        return fallback;
    }

    /** The pom's apparent indent unit: the indentation of the root's first child, else the first indented tag. */
    private static String indentUnit(String s, Element project) {
        if (!project.children.isEmpty() && indentOfOrEmpty(s, project).isEmpty()) {
            String ind = indentOfOrEmpty(s, project.children.get(0));
            if (!ind.isEmpty()) {
                return ind;
            }
        }
        for (String line : s.split("\n")) {
            int k = 0;
            while (k < line.length() && (line.charAt(k) == ' ' || line.charAt(k) == '\t')) {
                k++;
            }
            if (k > 0 && k < line.length() && line.charAt(k) == '<') {
                return line.substring(0, k);
            }
        }
        return DEFAULT_UNIT;
    }

    // ---- element helpers -------------------------------------------------------------------------

    private static Element project(Element document) {
        Element project = firstChild(document, "project");
        if (project == null) {
            throw new IllegalArgumentException("pom has no <project> root element");
        }
        return project;
    }

    private static Element firstChild(Element parent, String name) {
        for (Element child : parent.children) {
            if (child.name.equals(name)) {
                return child;
            }
        }
        return null;
    }

    private static List<Element> children(Element parent, String name) {
        List<Element> result = new ArrayList<>();
        for (Element child : parent.children) {
            if (child.name.equals(name)) {
                result.add(child);
            }
        }
        return result;
    }

    private static List<Element> magikDependencies(Element project) {
        Element deps = firstChild(project, "dependencies");
        List<Element> result = new ArrayList<>();
        if (deps != null) {
            for (Element dependency : children(deps, "dependency")) {
                if (isMagik(dependency)) {
                    result.add(dependency);
                }
            }
        }
        return result;
    }

    private static boolean isMagik(Element dependency) {
        return MAGIK_TYPE.equals(text(dependency, "type"));
    }

    private static String text(Element parent, String name) {
        Element child = firstChild(parent, name);
        return child == null ? null : child.text.toString().strip();
    }

    /** The version text, or null when absent or empty. */
    private static String versionOf(Element dependency) {
        String version = text(dependency, "version");
        return version == null || version.isEmpty() ? null : version;
    }

    private static Coordinate coordinate(Element dependency) {
        String groupId = text(dependency, "groupId");
        String artifactId = text(dependency, "artifactId");
        if (groupId == null || artifactId == null) {
            throw new IllegalArgumentException(
                    "magik-module dependency at offset " + dependency.start + " needs <groupId> and <artifactId>");
        }
        return new Coordinate(groupId, artifactId, versionOf(dependency));
    }

    private static int[] filled(int n) {
        int[] values = new int[n];
        Arrays.fill(values, -1);
        return values;
    }
}
