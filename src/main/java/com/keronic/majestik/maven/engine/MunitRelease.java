package com.keronic.majestik.maven.engine;

/**
 * Facts about munit, the Magik unit-test framework that ships with each engine release as the artifact
 * {@code com.keronic.majestik:munit:<engineVersion>} (docs/reports/2026-11-24-munit-test-spike.md).
 */
public final class MunitRelease {

    /** Maven artifactId of the munit jar in an engine release. */
    public static final String ARTIFACT_ID = "munit";

    /** Name the munit jar gets on the test JVM's classpath. */
    public static final String JAR_NAME = "munit.jar";

    /**
     * The module that a {@code <module>_test} module requires for munit ({@code requires munit_base} in module.def).
     * The munit jar provides it, but the jar has no {@code module_manifest.txt}, so the plugin names it here.
     */
    public static final String PROVIDED_MODULE = "munit_base";

    /** Packaging of a sibling {@code <module>_test} project (docs/architecture.md). */
    public static final String TEST_PACKAGING = "magik-test";

    private MunitRelease() {}
}
