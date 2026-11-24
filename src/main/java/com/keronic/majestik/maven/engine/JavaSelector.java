package com.keronic.majestik.maven.engine;

import java.nio.file.Path;
import java.util.function.Supplier;

/**
 * Chooses the {@code java} executable that forks the engine: an explicit setting, else the JDK toolchain of the
 * build, else the JVM running the plugin (docs/plan.md phase 4).
 */
public final class JavaSelector {

    /** Where the chosen executable came from. */
    public enum Source {
        EXPLICIT, TOOLCHAIN, DEFAULT
    }

    /** The chosen executable and its origin. */
    public record Selection(String java, Source source) {
        public Selection {
            if (java == null || java.isBlank()) {
                throw new IllegalArgumentException("java executable must not be blank");
            }
            if (source == null) {
                throw new IllegalArgumentException("source must not be null");
            }
        }
    }

    private JavaSelector() {}

    /**
     * @param explicit        the {@code magik.java} setting; blank or null means not set
     * @param toolchainJava   supplies the toolchain's {@code java} path, or null when there is no toolchain
     * @param defaultJava     the fallback, normally {@link EngineLauncher#defaultJava()}
     */
    public static Selection select(String explicit, Supplier<String> toolchainJava, Path defaultJava) {
        if (explicit != null && !explicit.isBlank()) {
            return new Selection(explicit.strip(), Source.EXPLICIT);
        }
        String fromToolchain = toolchainJava == null ? null : toolchainJava.get();
        if (fromToolchain != null && !fromToolchain.isBlank()) {
            return new Selection(fromToolchain.strip(), Source.TOOLCHAIN);
        }
        return new Selection(defaultJava.toString(), Source.DEFAULT);
    }
}
