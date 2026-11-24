package com.keronic.majestik.maven.generate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import com.keronic.majestik.maven.deps.Coordinate;
import com.keronic.majestik.maven.deps.PomDependencyEditor;

import javax.xml.parsers.DocumentBuilderFactory;

import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

class PomTemplatesTest {

    private static Document parse(String xml) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(false);
        return factory.newDocumentBuilder().parse(
                new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
    }

    /** Text of the direct child element {@code name} of {@code parent}, or null. */
    private static String child(Element parent, String name) {
        for (Node n = parent.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (n instanceof Element e && e.getTagName().equals(name)) {
                return e.getTextContent();
            }
        }
        return null;
    }

    private static Element childElement(Element parent, String name) {
        for (Node n = parent.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (n instanceof Element e && e.getTagName().equals(name)) {
                return e;
            }
        }
        return null;
    }

    private static List<String> modules(Document doc) {
        Element project = doc.getDocumentElement();
        Element modules = childElement(project, "modules");
        if (modules == null) {
            return List.of();
        }
        NodeList nodes = modules.getChildNodes();
        java.util.ArrayList<String> out = new java.util.ArrayList<>();
        for (int i = 0; i < nodes.getLength(); i++) {
            if (nodes.item(i) instanceof Element e && e.getTagName().equals("module")) {
                out.add(e.getTextContent());
            }
        }
        return out;
    }

    @Test
    void aggregatorHasCoordinatesModulesPluginAndEngineProperty() throws Exception {
        String xml = PomTemplates.aggregator("it.gen", "itprod", "1.0.0-SNAPSHOT",
                List.of("modules/gen_bar", "modules/gen_foo"), "2026.11.18.3",
                "com.keronic.majestik", "magik-maven-plugin", "0.1.0-SNAPSHOT");

        Document doc = parse(xml);
        Element project = doc.getDocumentElement();
        assertEquals("project", project.getTagName());
        assertEquals("it.gen", child(project, "groupId"));
        assertEquals("itprod", child(project, "artifactId"));
        assertEquals("1.0.0-SNAPSHOT", child(project, "version"));
        assertEquals("pom", child(project, "packaging"));
        assertEquals("2026.11.18.3", child(childElement(project, "properties"), "majestik.engine.version"));
        assertEquals(List.of("modules/gen_bar", "modules/gen_foo"), modules(doc));

        Element plugin = childElement(childElement(childElement(project, "build"), "plugins"), "plugin");
        assertEquals("com.keronic.majestik", child(plugin, "groupId"));
        assertEquals("magik-maven-plugin", child(plugin, "artifactId"));
        assertEquals("0.1.0-SNAPSHOT", child(plugin, "version"));
        assertEquals("true", child(plugin, "extensions"));
    }

    @Test
    void aggregatorWithoutModulesOmitsTheModulesElement() throws Exception {
        Document doc = parse(PomTemplates.aggregator("g", "p", "1", List.of(), "e", "g", "a", "v"));
        assertEquals(null, childElement(doc.getDocumentElement(), "modules"));
    }

    @Test
    void moduleHasParentPackagingAndNoDependenciesByDefault() throws Exception {
        String xml = PomTemplates.module("it.gen", "itprod", "1.0.0-SNAPSHOT", "gen_bar");

        Document doc = parse(xml);
        Element project = doc.getDocumentElement();
        Element parent = childElement(project, "parent");
        assertEquals("it.gen", child(parent, "groupId"));
        assertEquals("itprod", child(parent, "artifactId"));
        assertEquals("1.0.0-SNAPSHOT", child(parent, "version"));
        assertEquals("../../pom.xml", child(parent, "relativePath"));
        assertEquals("gen_bar", child(project, "artifactId"));
        assertEquals("magik-module", child(project, "packaging"));
        assertEquals(null, childElement(project, "dependencies"));
        assertFalse(xml.contains("<build>"));
    }

    @Test
    void moduleDependenciesAreAddedByTheDependencyEditor() throws Exception {
        String template = PomTemplates.module("it.gen", "itprod", "1.0.0-SNAPSHOT", "gen_foo");
        String xml = PomDependencyEditor.syncMagikDependencies(template,
                List.of(Coordinate.parse("it.gen:gen_bar:${project.version}")));

        Document doc = parse(xml);
        Element deps = childElement(doc.getDocumentElement(), "dependencies");
        Element dep = childElement(deps, "dependency");
        assertEquals("it.gen", child(dep, "groupId"));
        assertEquals("gen_bar", child(dep, "artifactId"));
        assertEquals("${project.version}", child(dep, "version"));
        assertEquals("magik-module", child(dep, "type"));
        assertTrue(xml.contains("\n  <dependencies>\n    <dependency>\n"), xml);
        assertEquals(List.of(Coordinate.parse("it.gen:gen_bar:${project.version}")),
                PomDependencyEditor.readMagikDependencies(xml));
    }

    @Test
    void valuesAreXmlEscaped() throws Exception {
        String xml = PomTemplates.module("a&b", "p<x>", "v\"1'", "m");
        Document doc = parse(xml);
        Element parent = childElement(doc.getDocumentElement(), "parent");
        assertEquals("a&b", child(parent, "groupId"));
        assertEquals("p<x>", child(parent, "artifactId"));
        assertEquals("v\"1'", child(parent, "version"));
        assertTrue(xml.contains("a&amp;b"));
    }
}
