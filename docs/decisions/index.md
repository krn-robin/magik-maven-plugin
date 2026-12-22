# Decisions

Each decision has a `status:` in its frontmatter. `accepted` decisions are settled. `proposed` ones are
chosen defaults that still need confirming. `open` ones are
waiting on evidence. `superseded` ones are kept for history and point to their replacement.

## Project shape

* [0001 One pom per SW module](0001-one-pom-per-module.md) - accepted; each Maven project builds exactly one SW module into one jar.
* [0002 Configurable module directory](0002-configurable-module-directory.md) - accepted; `moduleDirectory` defaults to `${basedir}`.
* [0006 Custom magik-module packaging](0006-custom-packaging.md) - accepted; the plugin supplies the lifecycle.

## Dependencies

* [0003 module.def is the dependency source of truth](0003-module-def-source-of-truth.md) - accepted; pom dependencies are derived from `requires`.
* [0004 Sync goal rewrites the pom, compile checks it](0004-sync-goal-rewrites-pom.md) - accepted; `sync-dependencies` plus a drift check.
* [0008 Compiling against prebuilt dependency jars](0008-prebuilt-dependency-compilation.md) - superseded by [0012](0012-classpath-module-loading.md).
* [0012 Classpath module loading and the compile classpath](0012-classpath-module-loading.md) - accepted; amended by 0014. Per-jar modules load from the classpath via an engine task, `magik:assemble` as a stopgap; the compile classpath part is replaced by 0014.
* [0014 Compile with dependency jars](0014-compile-with-dependency-jars.md) - accepted; compile puts majestik.jar and the dependency jars on the fork's classpath and the driver loads each dependency before building (amends 0012).

## Engine and toolchain

* [0005 Engine consumed as Maven artifacts](0005-engine-as-maven-artifact.md) - accepted; majestik.jar and the builder resolved by version.
* [0009 Maven 3 plugin API, Java 25](0009-maven3-api-java25.md) - accepted.
* [0010 Forked JVM with a generated driver](0010-forked-jvm-driver.md) - proposed (implemented, awaiting confirmation).
* [0018 Fat-jar membership is decided by the engine](0018-fat-jar-membership-is-the-engines.md) - proposed; the plugin drops the `ships_in_fat_jar` check and waits for an engine entry point that declares a module's layer.
* [0017 Batching engine forks is deferred](0017-fork-batching-deferred.md) - proposed; one fork per reactor waits for a real-product measurement, opt-in fast-start JVM options come first.
* [0011 Plugin coordinates and goal prefix](0011-coordinates.md) - proposed (implemented, awaiting confirmation); `com.keronic.majestik:magik-maven-plugin`, prefix `magik`.
* [0013 Engine version scheme and builder artifact](0013-engine-version-scheme.md) - proposed; version `YYYY.MM.DD.N` from the engine tag, installed by `scripts/install-engine-release.sh`.

## Scope

* [0007 Tests deferred](0007-tests-deferred.md) - accepted; amended by 0015. Version 1 has no munit goal, but the lifecycle keeps a test slot.
* [0015 Magik tests in a sibling project](0015-tests-in-sibling-project.md) - accepted; tests live in a sibling `<module>_test` project (amends 0007).
* [0016 Magik test packaging and magik:test](0016-magik-test-packaging.md) - proposed; `magik-test` packaging, munit from the engine release, Surefire XML results. Implemented and covered by ITs; design awaits confirmation.
