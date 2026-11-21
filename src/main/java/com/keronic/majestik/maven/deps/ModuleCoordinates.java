package com.keronic.majestik.maven.deps;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Maps module.def {@code requires} names to Maven coordinates (decision 0003).
 *
 * <p>Rules, applied per name: engine-provided modules are skipped; explicit mappings win; otherwise
 * {@code defaultGroupId:<name>} is used when a default group is configured; anything else is unmapped
 * and makes {@link #resolve} fail.
 */
public final class ModuleCoordinates {

    private final Set<String> engineProvided;
    private final Map<String, Coordinate> explicit;
    private final String defaultGroupId;
    private final String defaultVersion;

    /**
     * @param engineProvided   module names that live inside the engine jar and need no dependency; may be null
     * @param explicitMappings module name to {@code g:a} or {@code g:a:v}; may be null
     * @param defaultGroupId   group for unmapped modules, or null to make them errors
     * @param defaultVersion   version for mappings and defaults that carry no version of their own; may be null
     */
    public ModuleCoordinates(Set<String> engineProvided, Map<String, String> explicitMappings,
                             String defaultGroupId, String defaultVersion) {
        this.engineProvided = engineProvided == null ? Set.of() : new HashSet<>(engineProvided);
        Map<String, Coordinate> parsed = new LinkedHashMap<>();
        if (explicitMappings != null) {
            explicitMappings.forEach((name, coordinate) -> parsed.put(name, Coordinate.parse(coordinate)));
        }
        this.explicit = Map.copyOf(parsed);
        this.defaultGroupId = defaultGroupId;
        this.defaultVersion = defaultVersion;
    }

    /**
     * Resolves the requires names, in order, without duplicates.
     *
     * @throws UnmappedModuleException listing every name that could not be mapped
     */
    public List<Coordinate> resolve(List<String> requires) throws UnmappedModuleException {
        Set<Coordinate> result = new LinkedHashSet<>();
        Set<String> unmapped = new LinkedHashSet<>();
        for (String name : new LinkedHashSet<>(requires)) {
            if (engineProvided.contains(name)) {
                continue;
            }
            Coordinate mapping = explicit.get(name);
            if (mapping != null) {
                String version = mapping.version() != null ? mapping.version() : defaultVersion;
                result.add(new Coordinate(mapping.groupId(), mapping.artifactId(), version));
            } else if (defaultGroupId != null) {
                result.add(new Coordinate(defaultGroupId, name, defaultVersion));
            } else {
                unmapped.add(name);
            }
        }
        if (!unmapped.isEmpty()) {
            throw new UnmappedModuleException(List.copyOf(unmapped));
        }
        return List.copyOf(result);
    }
}
