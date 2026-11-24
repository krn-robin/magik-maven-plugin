package com.keronic.majestik.maven.engine;

import java.nio.file.Path;

/**
 * A resolved engine release.
 *
 * @param version     the engine version, e.g. {@code 2026.11.18.3}
 * @param majestikJar the {@code majestik.jar} from the local repository
 * @param builder     the {@code generic_builder.magik} extracted from the builder zip
 * @param munitJar    the {@code munit} jar of the same release, or {@code null} when it was not asked for
 */
public record EngineArtifacts(String version, Path majestikJar, Path builder, Path munitJar) {

    /** A release without munit, as the compile goal needs it. */
    public EngineArtifacts(String version, Path majestikJar, Path builder) {
        this(version, majestikJar, builder, null);
    }
}
