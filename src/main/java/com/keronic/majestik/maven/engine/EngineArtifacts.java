package com.keronic.majestik.maven.engine;

import java.nio.file.Path;

/**
 * A resolved engine release.
 *
 * @param version   the engine version, e.g. {@code 2026.11.18.3}
 * @param majestikJar the {@code majestik.jar} from the local repository
 * @param builder   the {@code generic_builder.magik} extracted from the builder zip
 */
public record EngineArtifacts(String version, Path majestikJar, Path builder) {
}
