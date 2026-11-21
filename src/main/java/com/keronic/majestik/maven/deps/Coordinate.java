package com.keronic.majestik.maven.deps;

/**
 * A Maven coordinate. The version is {@code null} when it is managed elsewhere (dependencyManagement).
 */
public record Coordinate(String groupId, String artifactId, String version) {

    /** Parses {@code groupId:artifactId} or {@code groupId:artifactId:version}. */
    public static Coordinate parse(String text) {
        if (text == null) {
            throw new IllegalArgumentException("coordinate is null");
        }
        String[] parts = text.strip().split(":", -1);
        boolean valid = (parts.length == 2 || parts.length == 3)
                && !parts[0].isBlank()
                && !parts[1].isBlank()
                && (parts.length == 2 || !parts[2].isBlank());
        if (!valid) {
            throw new IllegalArgumentException(
                    "expected groupId:artifactId or groupId:artifactId:version, got '" + text + "'");
        }
        return new Coordinate(parts[0].strip(), parts[1].strip(), parts.length == 3 ? parts[2].strip() : null);
    }

    @Override
    public String toString() {
        return version == null ? groupId + ":" + artifactId : groupId + ":" + artifactId + ":" + version;
    }
}
