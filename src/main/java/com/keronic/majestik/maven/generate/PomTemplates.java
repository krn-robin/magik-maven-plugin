package com.keronic.majestik.maven.generate;

import java.util.List;

/**
 * Plain-text pom templates for {@code magik:generate-poms} (decision 0001). Two-space indent, UTF-8, values escaped
 * for XML. The module pom's Magik dependencies are not part of the template: the caller adds them with
 * {@code PomDependencyEditor.syncMagikDependencies}.
 */
public final class PomTemplates {

    /** Relative path from a module pom to the product aggregator: modules sit at {@code <group>/<module>}. */
    static final String MODULE_RELATIVE_PATH = "../../pom.xml";
    static final String PACKAGING_MODULE = "magik-module";

    private PomTemplates() {
    }

    /**
     * The product aggregator: packaging {@code pom}, the modules, the magik plugin with extensions, and the engine
     * version as a property every module inherits.
     *
     * @param modulePaths       module paths relative to the product root ({@code group/module}), in build order
     * @param pluginGroupId     this plugin's groupId
     * @param pluginArtifactId  this plugin's artifactId
     * @param pluginVersion     this plugin's version
     */
    public static String aggregator(String groupId, String artifactId, String version, List<String> modulePaths,
                                    String engineVersion, String pluginGroupId, String pluginArtifactId,
                                    String pluginVersion) {
        StringBuilder b = new StringBuilder();
        b.append(header());
        b.append("  <modelVersion>4.0.0</modelVersion>\n");
        b.append("\n");
        element(b, "  ", "groupId", groupId);
        element(b, "  ", "artifactId", artifactId);
        element(b, "  ", "version", version);
        element(b, "  ", "packaging", "pom");
        b.append("\n");
        b.append("  <properties>\n");
        element(b, "    ", "majestik.engine.version", engineVersion);
        b.append("  </properties>\n");
        if (!modulePaths.isEmpty()) {
            b.append("\n");
            b.append("  <modules>\n");
            for (String path : modulePaths) {
                element(b, "    ", "module", path);
            }
            b.append("  </modules>\n");
        }
        b.append("\n");
        b.append("  <build>\n");
        b.append("    <plugins>\n");
        b.append("      <plugin>\n");
        element(b, "        ", "groupId", pluginGroupId);
        element(b, "        ", "artifactId", pluginArtifactId);
        element(b, "        ", "version", pluginVersion);
        element(b, "        ", "extensions", "true");
        b.append("      </plugin>\n");
        b.append("    </plugins>\n");
        b.append("  </build>\n");
        b.append("</project>\n");
        return b.toString();
    }

    /**
     * A module pom without dependencies: the parent is the product aggregator, packaging {@code magik-module}.
     */
    public static String module(String parentGroupId, String parentArtifactId, String parentVersion,
                                String artifactId) {
        StringBuilder b = new StringBuilder();
        b.append(header());
        b.append("  <modelVersion>4.0.0</modelVersion>\n");
        b.append("\n");
        b.append("  <parent>\n");
        element(b, "    ", "groupId", parentGroupId);
        element(b, "    ", "artifactId", parentArtifactId);
        element(b, "    ", "version", parentVersion);
        element(b, "    ", "relativePath", MODULE_RELATIVE_PATH);
        b.append("  </parent>\n");
        b.append("\n");
        element(b, "  ", "artifactId", artifactId);
        element(b, "  ", "packaging", PACKAGING_MODULE);
        b.append("</project>\n");
        return b.toString();
    }

    /** The XML declaration and the opening project tag, with the Maven 4.0.0 namespace. */
    private static String header() {
        return "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                + "<project xmlns=\"http://maven.apache.org/POM/4.0.0\"\n"
                + "         xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\"\n"
                + "         xsi:schemaLocation=\"http://maven.apache.org/POM/4.0.0 "
                + "https://maven.apache.org/xsd/maven-4.0.0.xsd\">\n";
    }

    private static void element(StringBuilder b, String indent, String name, String value) {
        b.append(indent).append('<').append(name).append('>').append(escape(value))
                .append("</").append(name).append(">\n");
    }

    static String escape(String value) {
        StringBuilder out = new StringBuilder(value.length());
        for (char c : value.toCharArray()) {
            switch (c) {
                case '&' -> out.append("&amp;");
                case '<' -> out.append("&lt;");
                case '>' -> out.append("&gt;");
                case '"' -> out.append("&quot;");
                case '\'' -> out.append("&apos;");
                default -> out.append(c);
            }
        }
        return out.toString();
    }
}
