package com.keronic.majestik.maven.engine;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.xml.parsers.DocumentBuilderFactory;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

/**
 * Orders the module preloads so that each module is loaded after the magik-module dependencies its own pom declares.
 * The engine refuses to load a module whose required module is not yet defined, and Maven's artifact list is not in
 * dependency order.
 */
public final class PreloadOrder {

    private static final String MAGIK_MODULE_TYPE = "magik-module";

    private PreloadOrder() {}

    /**
     * Returns {@code names} in dependency order: depth-first over {@code requires}, keeping the given order where
     * there is no constraint. A requirement outside {@code names} is ignored. Cycles are broken where they close.
     */
    public static List<String> sort(List<String> names, Map<String, List<String>> requires) {
        Set<String> wanted = new HashSet<>(names);
        Set<String> visited = new HashSet<>();
        List<String> out = new ArrayList<>();
        for (String name : names) {
            visit(name, wanted, requires, visited, out);
        }
        return List.copyOf(out);
    }

    private static void visit(String name, Set<String> wanted, Map<String, List<String>> requires,
            Set<String> visited, List<String> out) {
        if (!visited.add(name)) {
            return;
        }
        for (String required : requires.getOrDefault(name, List.of())) {
            if (wanted.contains(required)) {
                visit(required, wanted, requires, visited, out);
            }
        }
        out.add(name);
    }

    /**
     * The magik-module dependencies (artifactIds) declared by the pom of a module jar. The pom is either beside the jar
     * (a repository layout) or the {@code pom.xml} of the module whose {@code target/} holds the jar (a reactor build).
     * Answers none when no pom is found: the module then keeps its place in the order.
     */
    public static List<String> magikModuleRequires(Path jar) throws IOException {
        Path pom = pomFor(jar);
        if (pom == null) {
            return List.of();
        }
        return parse(pom);
    }

    static Path pomFor(Path jar) {
        String file = jar.getFileName().toString();
        String base = file.endsWith(".jar") ? file.substring(0, file.length() - ".jar".length()) : file;
        Path sibling = jar.resolveSibling(base + ".pom");
        if (Files.isRegularFile(sibling)) {
            return sibling;
        }
        Path parent = jar.getParent();
        if (parent != null && parent.getFileName() != null && parent.getFileName().toString().equals("target")
                && parent.getParent() != null) {
            Path moduleDir = parent.getParent().resolve("pom.xml");
            if (Files.isRegularFile(moduleDir)) {
                return moduleDir;
            }
        }
        return null;
    }

    static List<String> parse(Path pom) throws IOException {
        Document doc;
        try {
            DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
            f.setNamespaceAware(false);
            f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            doc = f.newDocumentBuilder().parse(pom.toFile());
        } catch (Exception e) {
            throw new IOException("cannot read " + pom, e);
        }
        List<String> out = new ArrayList<>();
        NodeList deps = doc.getElementsByTagName("dependency");
        for (int i = 0; i < deps.getLength(); i++) {
            Node node = deps.item(i);
            if (!(node instanceof Element dep)) {
                continue;
            }
            if (MAGIK_MODULE_TYPE.equals(childText(dep, "type"))) {
                String artifactId = childText(dep, "artifactId");
                if (artifactId != null) {
                    out.add(artifactId);
                }
            }
        }
        return List.copyOf(out);
    }

    private static String childText(Element parent, String tag) {
        for (Node c = parent.getFirstChild(); c != null; c = c.getNextSibling()) {
            if (c instanceof Element e && tag.equals(e.getTagName())) {
                return e.getTextContent().strip();
            }
        }
        return null;
    }
}
