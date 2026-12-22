---
type: Plan
title: Plan
description: Phased delivery of magik-maven-plugin - dependency-loading spike, single-module compile, integration tests, dependency sync and check, reactor polish, then tests - with status per phase and known follow-ups.
tags: [plan, roadmap]
timestamp: 2026-12-22T12:00:00+01:00
resource: ../pom.xml
---

# Plan

Each phase ends green (`mvn verify`, plus ITs from phase 2) with docs and [log.md](log.md) updated.

Status as of 2026-12-22 (commit bd4b090, not pushed; `origin/main` is at ca76773). Earlier: 2026-12-17 (commit 43b0161): phases 0–3 done apart from the follow-ups below. Phase 4 partly done;
`generate-poms` and opt-in fast start are done. Compile with dependency jars ([0014](decisions/0014-compile-with-dependency-jars.md)) is done.
Phase 5, `magik:test`, is done. 180 unit tests and 15 ITs green (`mvn verify`, `mvn -Prun-its verify`).

## Phase 0: Spike and engine prerequisites (done)

Goal: settle [0008](decisions/0008-prebuilt-dependency-compilation.md) with evidence. No plugin code.

1. Two hand-made modules under `src/it/spike/` (outside the build): `bar` (per-jar, defines an
   exemplar and a method) and `foo` (`requires bar`, uses `bar` at load time and from a method). Done.
2. Build `bar.jar` with a hand-written driver against the engine's `majestik.jar` and
   `generic_builder.magik`. Done.
3. Stage **only** `foo`. Build with `-cp majestik.jar:bar.jar`, then run it. Done.
4. Record the result in [the spike report](reports/2026-11-21-dependency-loading-spike.md). Done. Supersede
   0008 with the chosen option: done, see [0012](decisions/0012-classpath-module-loading.md). The engine task
   is drafted as task 14380 (`~/src/majestik/tasks/tasks/task14380-load-module-finds-classpath-module-jars.md`, uncommitted).
5. The list of modules provided by `majestik.jar` is read from its `module_manifest.txt` (15 modules) by
   `EngineModules`. Done.
6. Engine release to Maven: `scripts/install-engine-release.sh` installs a release directory into `~/.m2`
   (see [0013](decisions/0013-engine-version-scheme.md)). Done as an interim workaround.

## Phase 1: Single-module compile (done)

Goal: `mvn install` on a module with no Magik dependencies produces a jar that runs.

- `ModuleDef` parser with unit tests.
- `EngineResolver`, `CompRootStager`, `DriverWriter`, `EngineLauncher`, with unit tests.
- `CompileMojo`, `PackageModuleMojo`, `components.xml` lifecycle and artifact handler.
- Fail fast: a `_test` module name is rejected. Fat-jar membership is no longer checked here ([0018](decisions/0018-fat-jar-membership-is-the-engines.md)).
  A missing or invalid `load_list.txt` is reported by `LoadList` before the engine starts, with every problem and its line number.

## Phase 2: Integration tests (done)

- `maven-invoker-plugin` wired under profile `run-its`, with a local repo seeded with the engine artifacts
  (`src/it/settings.xml`).
- Done: `hello` (no deps; builds, checks the manifest and the installed jar, runs the jar with `load_module`),
  `module-dir` (moduleDirectory = `src/main/magik`), `bad-load-list` (expected failure). The `fat-jar-rejected`
  IT was removed with the fat-jar rule ([0018](decisions/0018-fat-jar-membership-is-the-engines.md)).

## Phase 3: Dependencies (done apart from compile with dependency jars)

- Done: `ModuleCoordinates` mapping (engine-provided → none, explicit `<moduleMappings>`, `defaultGroupId`).
- Done: `CheckDependenciesMojo` (validate) and `SyncDependenciesMojo` (rewrite that keeps formatting), with tests.
- Done: `AssembleMojo` (`magik:assemble`), the stopgap that copies `majestik.jar` and module jars
  into `target/magik-runtime/` with a `run.sh`.
- Done: reactor IT `reactor-deps` (`bar` ← `foo`: built, assembled and run), `dependency-drift` (build fails),
  `sync-fixes-drift`, and `external-dependency` (a dependency from the local repository).
- Done: compile with dependency jars ([0014](decisions/0014-compile-with-dependency-jars.md)): copy
  `majestik.jar` and the dependency jars to `target/magik/engine-libs/`, put them on the fork's classpath, and
  `load_module` each dependency in the driver before `build_one`. The build stamp then includes the dependency
  jar hashes. IT: `compile-time-dependency` (a module that defines a method on a dependency's exemplar).

## Phase 4: Polish

- Incremental build: done. `target/magik/build.stamp` fingerprints the staged sources, `product.def`, the
  builder, the engine and plugin versions and the JVM arguments; `-Dmagik.force=true` overrides it. IT `incremental`.
- Done: JDK toolchain and `magik.java` selection (`magik.java`, then the toolchain, then `java.home`), `magik.skip`,
  `magik.jvmArgs`, `magik.debug` (`-Dmagik.debug.throw=true`).
- Done: `magik:generate-poms` converts an existing SW product into a reactor: product aggregator plus one pom per
  module, concrete dependency versions from `requires`, skips `*_test` modules and nested products (IT `generate-poms`,
  [architecture](architecture.md#converting-an-existing-product)). An archetype is not needed for now.
- Deferred: one fork per reactor (mirror `build_separate_jars`), per [0017](decisions/0017-fork-batching-deferred.md).
  Measure it on one real product module first.
- Done: opt-in fast start for the engine fork, `-Dmagik.fastStart=true` on `magik:compile` and `magik:test` (C1,
  SerialGC, per-project AppCDS archive; about 0.3 s per fork with a warm archive). Still open: validate C1 on a large
  module before recommending it as a default ([0017](decisions/0017-fork-batching-deferred.md)). IT `fast-start`.

## Phase 5: magik:test (done)

Decided on 2026-11-24: tests live in a sibling `<module>_test` project ([0015](decisions/0015-tests-in-sibling-project.md),
amends [0007](decisions/0007-tests-deferred.md)).

- Done: the `magik-test` packaging, the test-compile driver and `magik:test` as set out in
  [0016](decisions/0016-magik-test-packaging.md) (proposed). Results go to `target/surefire-reports/TEST-<module>.xml`,
  and the build fails on failures, errors, a non-zero exit or a missing summary.
- Evidence: the [munit spike](reports/2026-11-24-munit-test-spike.md).
- ITs: `munit-tests` (2 passing), `munit-failing` (1 fail + 1 error → build fails, XML checked), `munit-failure-ignore`.
- Design points: the test module.def keeps `requires munit_base`, treated as provided for `magik-test` projects (the
  munit jar has no `module_manifest.txt`); test classes come from the `args` of the `test` stanza; the transient
  prefix is read from each jar's `compiledBootstrap.list`; `skipTests`/`maven.test.skip` skip running, not compiling.
- Unverified: multi-line failure messages (only single-line details were exercised); per-test timing (Surefire
  `time` is 0); behaviour in a real Smallworld session.
- The engine gaps below are worked around in the plugin.

## Known issues / follow-ups

Integration tests:

- Maven 4 picks maven-install-plugin 4.0.0-beta-3 for an unversioned lifecycle binding, which fails in
  reactors (`MavenProject cannot be cast to org.apache.maven.api.Project`). The `magik-module` lifecycle
  now pins maven-install-plugin and maven-deploy-plugin 3.1.3 in `components.xml`.

- The invoker's default Groovy 4 cannot read Java 25 classes (major 69) in the post-build hook. The
  `run-its` profile overrides it with Groovy 5.0.2.
- Engine artifacts installed with `install:install-file` have no checksums, so `src/it/settings.xml` sets
  `checksumPolicy=warn` for the IT repository.
- ITs need `majestik.engine.version` passed through the invoker properties.
- A per-jar exemplar needs its own `new` method, which calls `_clone`.
- `EngineResolver.resolve()` is covered only by the ITs, not by unit tests.

PomDependencyEditor limitations (see its class comment):

- Fallback indentation for a new dependency is 4 spaces deeper than the `<dependencies>` element.
- No `${...}` interpolation of values.
- Moved blocks keep their original indentation.

Plugin:

- Bad load-list entries are reported by `LoadList` before the engine starts (IT `bad-load-list`). The engine's own
  message for the same error has not been compared with it.

Engine:

- Fat-jar ITs still declare `ships_in_fat_jar false`. The pinned engine (2026.11.18.3) needs it; the new engine
  treats it as dead text. Remove it from the fixtures when the plugin moves to an engine that builds per-module jars.
- The engine task for classpath loading ([0012](decisions/0012-classpath-module-loading.md)) is engine task 14380 (draft, uncommitted).
  Until it lands, `magik:assemble` colocates jars with `majestik.jar`, and compile uses the copy step of 0014.
- The builder's own load-list comment says entries are relative to `source/`. For the root list they are relative
  to the module root's `load_list.txt` directory, as `LoadList` checks them. Candidate engine doc fix in the
  `generic_builder` Grammar comment.

## Engine gaps (candidate tasks, not filed)

Found by the munit spike ([report](reports/2026-11-24-munit-test-spike.md)). None of these is filed as an engine task.

- `generic_builder.build_one` exits 0 for an unknown module, such as a `*_test` module. It should fail loudly.
- `write_bare_jvm` writes no `module_manifest.txt` row for `*_test` jars, so `load_module` cannot load a test jar.
- `Main` does not run the munit transients of a `-cp` jar. A call such as `munit.run_bootstrap()` would replace the
  `run_transients` prefix.
- `munit_xml_base` ships only as source. It should be in `munit-1.jar` or its own jar, and its load noise should stay off stdout.
- munit has no documented listener base class. The ten-message `mtest_result` contract is undocumented, and the
  `test_listener_interface` mixin is not in `munit-1.jar`.
- No supported way to enumerate a module's test classes from its `test` stanza.

From the fat-jar change ([0018](decisions/0018-fat-jar-membership-is-the-engines.md), 2026-12-22), not filed:

- No entry point declares a module's layer for a build. The engine reads `scripts/layer-manifest.txt` under the build
  tree and fails with "module X is in no layer-manifest row". The plugin stages one module into a comp root with no
  manifest, so per-module compile cannot work on the new engine. Wanted: a per-build layer declaration (or a manifest
  the caller supplies). The plugin must not fabricate the engine's manifest.
- Engine side, 2026-12-22: `build_one` without a layer manifest is implemented in `generic_builder.magik` (uncommitted, untested).
  Plugin side is unchanged; the change reaches us only through a release, and no bootable jar exists to test it.
  Tested snapshots (`2026.12.22-local`, `-nb`) fail with `Undefined global: generic_builder`, so neither is pinned.
- The checkout's `majestik.jar` (22 Dec 09:12, engine HEAD 31c8c4e6c with uncommitted changes) fails its own smoke driver
  with `Module bootstrap.1 not known to the system`. Its builder is not recorded: the stamp names `builder_sha256` 971dcd…,
  which no file on disk matches.
- Release `gated-green-engine-2026-12-20-4`: the `majestik.jar` in `~/src/majestik/compat/engine` (`c159297b…`) does not match
  `ENGINE.sha256` (`8a53ce…`), so `scripts/install-engine-release.sh` refuses it.

From earlier work:

- `generic_builder`'s Grammar comment says root `load_list` entries resolve relative to `source/`. They resolve relative
  to the module root's directory, as `LoadList` checks. Candidate doc fix.
- Draft task 14380 (filed as a draft in `~/src/majestik/tasks/tasks/`, uncommitted): `load_module` finds per-jar modules
  on the classpath, not only beside `majestik.jar`. See [0012](decisions/0012-classpath-module-loading.md).

## Later

- A runnable distribution or `exec` goal, if `magik:assemble` is kept.
- Keep engine publishing on the list: engine releases go to a Maven repository as part of `engine-release.sh`
  ([0013](decisions/0013-engine-version-scheme.md)). Until then `install-engine-release.sh` installs them, including
  the `munit` artifact that `magik:test` needs ([0016](decisions/0016-magik-test-packaging.md)).
