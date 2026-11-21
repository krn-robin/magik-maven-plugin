package com.keronic.majestik.maven.deps;

import java.util.List;

/** Thrown when a module.def {@code requires} name has no Maven coordinate (decision 0003). */
public final class UnmappedModuleException extends Exception {

    private static final long serialVersionUID = 1L;

    private final List<String> moduleNames;

    public UnmappedModuleException(List<String> moduleNames) {
        super(message(moduleNames));
        this.moduleNames = List.copyOf(moduleNames);
    }

    /** All unmapped module names, in requires order. */
    public List<String> moduleNames() {
        return moduleNames;
    }

    private static String message(List<String> moduleNames) {
        return "No Maven coordinates for required module(s): " + String.join(", ", moduleNames)
                + ". Fix it by adding each one to <moduleMappings> (module name -> groupId:artifactId[:version]),"
                + " or by setting <defaultGroupId> so that unmapped modules resolve to"
                + " <defaultGroupId>:<module name>.";
    }
}
