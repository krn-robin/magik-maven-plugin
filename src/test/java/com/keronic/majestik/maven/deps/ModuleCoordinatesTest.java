package com.keronic.majestik.maven.deps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ModuleCoordinatesTest {

    private static Coordinate c(String text) {
        return Coordinate.parse(text);
    }

    @Test
    void engineProvidedModulesAreSkipped() throws Exception {
        ModuleCoordinates mapping = new ModuleCoordinates(Set.of("runtime"), Map.of(), "com.example.sw", "1.0");
        assertEquals(List.of(c("com.example.sw:sw_core:1.0")),
                mapping.resolve(List.of("runtime", "sw_core")));
    }

    @Test
    void explicitMappingWinsOverDefaultAndUsesItsOwnVersion() throws Exception {
        ModuleCoordinates mapping = new ModuleCoordinates(Set.of(),
                Map.of("sw_core", "other.group:core:4.2"), "com.example.sw", "1.0");
        assertEquals(List.of(c("other.group:core:4.2")), mapping.resolve(List.of("sw_core")));
    }

    @Test
    void explicitMappingWithoutVersionUsesDefaultVersion() throws Exception {
        ModuleCoordinates mapping = new ModuleCoordinates(Set.of(),
                Map.of("sw_core", "other.group:core"), "com.example.sw", "1.0");
        assertEquals(List.of(c("other.group:core:1.0")), mapping.resolve(List.of("sw_core")));
    }

    @Test
    void defaultGroupIdAppliesToUnmappedNamesWithDefaultVersion() throws Exception {
        ModuleCoordinates mapping = new ModuleCoordinates(Set.of(), Map.of(), "com.example.sw", null);
        assertEquals(List.of(new Coordinate("com.example.sw", "sw_core", null)),
                mapping.resolve(List.of("sw_core")));
    }

    @Test
    void keepsRequiresOrderAndDeduplicates() throws Exception {
        ModuleCoordinates mapping = new ModuleCoordinates(Set.of("runtime"), Map.of(), "g", "1");
        assertEquals(List.of(c("g:b:1"), c("g:a:1"), c("g:c:1")),
                mapping.resolve(List.of("b", "runtime", "a", "b", "c", "a")));
    }

    @Test
    void duplicateExplicitMappingsCollapse() throws Exception {
        ModuleCoordinates mapping = new ModuleCoordinates(Set.of(),
                Map.of("a", "g:shared:1", "b", "g:shared:1"), null, null);
        assertEquals(List.of(c("g:shared:1")), mapping.resolve(List.of("a", "b")));
    }

    @Test
    void unmappedNamesAreAllListedInTheException() {
        ModuleCoordinates mapping = new ModuleCoordinates(Set.of("runtime"),
                Map.of("mapped", "g:mapped:1"), null, "1");
        UnmappedModuleException e = assertThrows(UnmappedModuleException.class,
                () -> mapping.resolve(List.of("mapped", "first", "runtime", "second", "first")));
        assertEquals(List.of("first", "second"), e.moduleNames());
        assertEquals(true, e.getMessage().contains("first, second"));
        assertEquals(true, e.getMessage().contains("<moduleMappings>"));
        assertEquals(true, e.getMessage().contains("<defaultGroupId>"));
    }
}
