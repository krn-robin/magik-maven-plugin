package com.keronic.majestik.maven.mojo;

import org.apache.maven.execution.MavenSession;
import org.apache.maven.toolchain.Toolchain;
import org.apache.maven.toolchain.ToolchainManager;

/** Looks up the {@code java} executable of the JDK toolchain selected for the build, if there is one. */
final class ToolchainJava {

    private ToolchainJava() {}

    /** The toolchain's {@code java} path, or null when no JDK toolchain is configured for this build. */
    static String jdkJava(ToolchainManager toolchainManager, MavenSession session) {
        if (toolchainManager == null || session == null) {
            return null;
        }
        Toolchain toolchain = toolchainManager.getToolchainFromBuildContext("jdk", session);
        return toolchain == null ? null : toolchain.findTool("java");
    }
}
