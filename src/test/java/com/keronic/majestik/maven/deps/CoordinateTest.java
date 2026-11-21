package com.keronic.majestik.maven.deps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class CoordinateTest {

    @Test
    void parsesGroupAndArtifactWithoutVersion() {
        Coordinate c = Coordinate.parse("com.example.sw:sw_core");
        assertEquals("com.example.sw", c.groupId());
        assertEquals("sw_core", c.artifactId());
        assertNull(c.version());
        assertEquals("com.example.sw:sw_core", c.toString());
    }

    @Test
    void parsesGroupArtifactAndVersion() {
        Coordinate c = Coordinate.parse("com.example.sw:sw_core:2.1");
        assertEquals(new Coordinate("com.example.sw", "sw_core", "2.1"), c);
        assertEquals("com.example.sw:sw_core:2.1", c.toString());
    }

    @Test
    void rejectsMalformedText() {
        assertThrows(IllegalArgumentException.class, () -> Coordinate.parse(null));
        assertThrows(IllegalArgumentException.class, () -> Coordinate.parse(""));
        assertThrows(IllegalArgumentException.class, () -> Coordinate.parse("artifactOnly"));
        assertThrows(IllegalArgumentException.class, () -> Coordinate.parse("g:a:v:extra"));
        assertThrows(IllegalArgumentException.class, () -> Coordinate.parse(":a"));
        assertThrows(IllegalArgumentException.class, () -> Coordinate.parse("g:"));
        assertThrows(IllegalArgumentException.class, () -> Coordinate.parse("g:a:"));
    }
}
