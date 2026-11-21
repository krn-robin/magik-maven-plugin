---
type: Plan
title: Plan
description: Phased delivery of magik-maven-plugin — dependency-loading spike, single-module compile, integration tests, dependency sync and check, reactor polish, then tests — with status per phase and known follow-ups.
tags: [plan, roadmap]
timestamp: 2026-11-21T21:30:00+01:00
resource: ../pom.xml
---

# Plan

Each phase ends green (`mvn verify`, plus ITs from phase 2) with docs and [log.md](log.md) updated.

Status as of 2026-11-21: phases 0–3 done apart from the follow-ups below; 93 unit tests and 3 ITs green.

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
- Fail fast: `ships_in_fat_jar` not `false` is rejected, and a `_test` module name is rejected.
  A missing `load_list.txt` is not checked by the plugin; the engine reports it.

## Phase 2: Integration tests (done for the hello IT)

- `maven-invoker-plugin` wired under profile `run-its`, with a local repo seeded with the engine artifacts
  (`src/it/settings.xml`).
- Done: `hello` (no deps). It builds, checks the manifest and the installed jar, and runs the jar with
  `load_module`.
- Not yet in `src/it/`: `module-dir` (moduleDirectory = `src/main/magik`), `bad-load-list` (expected
  failure), `fat-jar-rejected`. See follow-ups.

## Phase 3: Dependencies (mostly done)

- Done: `ModuleCoordinates` mapping (engine-provided → none, explicit `<moduleMappings>`, `defaultGroupId`).
- Done: `CheckDependenciesMojo` (validate) and `SyncDependenciesMojo` (rewrite that keeps formatting), with tests.
- Done: compile classpath for the fork is `majestik.jar` alone ([0012](decisions/0012-classpath-module-loading.md)).
- Done: `AssembleMojo` (`magik:assemble`), the stopgap that copies `majestik.jar` and module jars
  into `target/magik-runtime/` with a `run.sh`.
- Done: reactor IT `bar` ← `foo` (built, assembled and run) and `dependency-drift` (build fails). Still to do: sync fixes drift, external `bar` from
  the local repo.

## Phase 4: Polish

- Incremental build: skip the fork when sources, `module.def`, deps and engine version are
  unchanged (stamp file in `target/magik/`).
- JDK toolchain support, `magik.skip`, `jvmArgs`, `-Dmagik.debug.throw`.
- Optional: one fork per reactor (mirror `build_separate_jars`).
- An archetype or `generate-poms` goal for converting an existing SW product.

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

Engine:

- The engine task for classpath loading ([0012](decisions/0012-classpath-module-loading.md)) is engine task 14380 (draft, uncommitted).
  Until it lands, `magik:assemble` colocates jars with `majestik.jar`.
- Compile-time-needed dependencies (macros, constants) are untested. Add a spike case.

## Later

- `magik:test` with munit ([0007](decisions/0007-tests-deferred.md)).
- A runnable distribution or `exec` goal, if `magik:assemble` is kept.
- Engine publishes to a Maven repository as part of `engine-release.sh`
  ([0013](decisions/0013-engine-version-scheme.md)).
