---
type: Reference
title: Architecture
description: How magik-maven-plugin turns one SW Magik module into a Majestik jar - lifecycle, components, the build data flow with its incremental stamp, comp_root staging, the generated engine driver, dependency derivation, the compile and runtime classpath models, converting an existing product, the in-progress test packaging, and the engine contract it relies on.
tags: [architecture, maven, engine, generate-poms, testing]
timestamp: 2026-12-22T12:00:00+01:00
resource: ../src/main/java/com/keronic/majestik/maven
---

# Architecture

## In one picture

```
 pom.xml (packaging magik-module)          module dir (moduleDirectory, default basedir)
   │  dependencies <type>magik-module</type>   │  module.def  load_list.txt  source/  resources/
   ▼                                           ▼
 validate ── check-dependencies ── ModuleDef.parse(requires)  ⇄  pom Magik deps   (fail on drift)
 compile ─── compile ─┬─ LoadList        → fails early, listing every missing load-list entry
                      ├─ EngineResolver  → majestik.jar + generic_builder.magik  (~/.m2, by engineVersion)
                      ├─ BuildStamp      → up to date? skip the rest
                      ├─ CompRootStager  → target/magik/comp_root/<product>/product.def
                      │                                        /<product>/<group>/<module>/…
                      ├─ engine-libs/    → majestik.jar + dependency jars (0014)
                      ├─ DriverWriter    → target/magik/driver.magik  (+ load_module per dependency, 0014)
                      └─ EngineLauncher  → java -cp majestik.jar com.keronic.majestik.runtime.Main driver.magik
                                            ⇒ target/magik/libs/<jar_base>.jar   (+ MAJESTIK_BUILD_COMPLETE sentinel)
 package ─── package-module ── copy to target/${finalName}.jar, project.getArtifact().setFile(…)
 install/deploy ── standard plugins
```

`mvn magik:sync-dependencies` (no lifecycle binding) rewrites the pom's Magik deps from `requires`.
`mvn magik:assemble` is a stopgap for running a built module with its dependencies; see
[Dependencies at compile and run time](#dependencies-at-compile-and-run-time).

## Components (`com.keronic.majestik.maven`)

| Package | Class | Responsibility |
|---|---|---|
| `mojo` | `CompileMojo` | Orchestrates the load-list check, the build stamp, staging, driver generation, the forked engine run and output checks |
| `mojo` | `ToolchainJava` | Looks up the `java` of the build's JDK toolchain, if one is configured |
| `mojo` | `PackageModuleMojo` | Sets the engine-written jar as the project's main artifact |
| `mojo` | `CheckDependenciesMojo` | Fails on drift between `requires` and the pom's `magik-module` deps ([0004](decisions/0004-sync-goal-rewrites-pom.md)) |
| `mojo` | `SyncDependenciesMojo` | Rewrites the pom's `magik-module` deps, keeping formatting |
| `mojo` | `AbstractDependencyMojo` | Shared parameters and logic for the two dependency goals: derives wanted deps from `requires`, compares with the pom |
| `mojo` | `AssembleMojo` | Copies `majestik.jar` and module jars into `target/magik-runtime/` with a `run.sh` ([0012](decisions/0012-classpath-module-loading.md), stopgap) |
| `mojo` | `GeneratePomsMojo` | `magik:generate-poms`, runs without a project: writes the product aggregator pom and one pom per module from module.def `requires` ([0001](decisions/0001-one-pom-per-module.md), [0003](decisions/0003-module-def-source-of-truth.md)). Never edits module.def; keeps existing poms unless `magik.overwrite` ([converting a product](#converting-an-existing-product)) |
| `moduledef` | `ModuleDef` | Java parser for the `module.def` subset: header (name, version), `requires`, `defines_jar`, other sections kept raw; one-liners `hidden` and `language <token>` have no `end` |
| `deps` | `ModuleCoordinates` | module name → GAV mapping: engine-provided (skipped), explicit mappings, default groupId ([0003](decisions/0003-module-def-source-of-truth.md)) |
| `deps` | `Coordinate` | groupId, artifactId and optional version of one dependency |
| `deps` | `PomScanner` | Minimal, position-tracking scanner over `pom.xml` text, used by the editor |
| `deps` | `PomDependencyEditor` | Formatting-preserving edit of the project-level Magik `<dependency>` entries ([0004](decisions/0004-sync-goal-rewrites-pom.md)) |
| `deps` | `UnmappedModuleException` | Thrown when a `requires` name has no mapping and is not engine-provided. The build fails; the plugin never guesses |
| `engine` | `EngineResolver` | Resolves the `majestik` jar and the `builder` zip for `engineVersion` through Maven Resolver, extracts the builder and checks `ENGINE.sha256` ([0005](decisions/0005-engine-as-maven-artifact.md), [0013](decisions/0013-engine-version-scheme.md)) |
| `engine` | `EngineArtifacts` | Record of a resolved release: version, `majestik.jar` path, builder path |
| `engine` | `EngineModules` | Reads the engine-provided module names from `module_manifest.txt` inside `majestik.jar` ([0003](decisions/0003-module-def-source-of-truth.md)) |
| `engine` | `EngineResolutionException` | Engine release cannot be resolved or extracted. The message points to `scripts/install-engine-release.sh` |
| `engine` | `LoadList` | Checks `load_list.txt` before the engine starts: every entry, subdirectory list and cycle, reported with its line number |
| `engine` | `BuildStamp` | Fingerprint of the compile inputs, stored as `target/magik/build.stamp`; a match skips the fork ([incremental build](#incremental-build)) |
| `engine` | `JavaSelector` | Chooses the `java` that forks the engine: `magik.java`, else the JDK toolchain, else the JVM running Maven |
| `engine` | `CompRootStager` | Builds the fake comp_root the engine's discovery expects |
| `engine` | `DriverWriter` | Renders the `.magik` driver from `driver.magik.tmpl` |
| `engine` | `EngineLauncher` | Forks the chosen JVM, streams output into the log, checks exit code and sentinel ([0010](decisions/0010-forked-jvm-driver.md)) |
| `engine` | `EngineFailureException` | The forked engine exited non-zero or did not print the completion sentinel |
| `engine` | `ModuleJars` | Names a module jar by its `Bundle-Name` manifest entry, the name `load_module` looks for (`<name>.jar`) |
| `engine` | `EngineLibs` | Recreates `target/magik/engine-libs/` with copies of `majestik.jar` and the dependency jars for the engine fork ([0014](decisions/0014-compile-with-dependency-jars.md)) |
| `engine` | `RuntimeAssembler` | Lays out a runnable directory: `majestik.jar`, module jars and a `run.sh` ([0012](decisions/0012-classpath-module-loading.md), stopgap) |
| `generate` | `ProductScanner` | Walks a product tree the way `generic_builder` does (`<group>/<module>/module.def` under a `product.def`). Skips the `build` and `test` groups, nested products and `*_test` modules, each with a reason; rejects duplicate module names |
| `generate` | `PomTemplates` | Plain-text pom templates for the product aggregator and the module poms, values XML-escaped. Module dependencies are added afterwards by `PomDependencyEditor` |
| root | `PluginDefaults` | Engine and plugin version baked in at build time from `src/main/resources-filtered/com/keronic/majestik/maven/defaults.properties` (filtered by the pom). Used when no project sets `majestik.engine.version`, and by goals that run without a project |

## Build data flow

`magik:compile`, in order (`CompileMojo.compile`):

1. **Validate the load list.** `LoadList` reads `<module>/load_list.txt` and fails with every missing entry before
   the engine starts. The builder reads the list at the module root, so `source/` is not the root list.
2. **Resolve the engine.** `EngineResolver` gives `majestik.jar` and `generic_builder.magik` for `engineVersion`.
3. **Stamp check.** `BuildStamp` is computed over the inputs. If `build.stamp` matches and the module jar exists,
   the build stops here with "up to date". `-Dmagik.force=true` skips this check. A failed build deletes the stamp.
4. **Stage.** `CompRootStager` copies the module into `target/magik/comp_root/`.
5. **Engine classpath ([0014](decisions/0014-compile-with-dependency-jars.md)).** `majestik.jar` and the
   resolved `magik-module` dependency jars, transitively, are copied into `target/magik/engine-libs/`, each named by
   its `Bundle-Name` (`EngineLibs`). The fork's classpath is those copies.
6. **Driver.** `DriverWriter` renders `driver.magik`. With 0014 it also calls `load_module` for each dependency
   before `build_one`.
7. **Fork.** `JavaSelector` picks the `java`: `magik.java`, then the JDK toolchain, then `java.home`. The engine
   runs with `-cp` on the libs above, `-Dmagik.debug.throw=true` when `magik.debug` is set, and any `magik.jvmArgs`.
8. **Check.** Exit code 0, the `MAJESTIK_BUILD_COMPLETE` sentinel and `libs/<jar_base>.jar` must all be present.
9. **Stamp.** On success, `BuildStamp.write` stores the new fingerprint, and the module jar path is set as the
   `magik.moduleJar` context value for `package-module`.

### Incremental build

The stamp (`target/magik/build.stamp`) is a SHA-256 over: the files the stager would copy (relative path and content,
with the same exclusions as `CompRootStager`), `product.def`, the builder, and the settings `engine`, `plugin`,
`product`, `group` and `jvmArgs`. Paths are sorted, so the result does not depend on the walk order. The
`work` directory itself is never part of the fingerprint. Under 0014, dependency jar hashes are added.

Overrides: `-Dmagik.force=true` ignores the stamp; `-Dmagik.skip=true` skips the goal entirely.

**Fast start (opt-in, `magik.fastStart`).** `FastStart` adds `-XX:TieredStopAtLevel=1 -XX:+UseSerialGC` to the fork and,
on JDK 19+, an AppCDS archive under `target/magik/cds/`, written by `-XX:+AutoCreateSharedArchive`. The archive name
carries `majestik.jar`'s SHA-256, the JDK version and a digest of the classpath, because the JVM rejects an archive
whose classpath jars changed and does not rewrite it. `EngineLibs` copies keep the source mtime for the same reason.
The setting is not in the stamp, since it does not change the output. Conflicting `magik.jvmArgs` fail the build.

## comp_root staging

`generic_builder.discover_modules()` only finds `COMP_ROOT/<product>/<group>/<module>/module.def`
when `COMP_ROOT/<product>/product.def` exists. It skips groups named `build` or `test` and
modules ending in `_test`. The module's bare name is its directory name. So the stager writes:

```
target/magik/comp_root/
  <product>/product.def            copied from the nearest ancestor product.def, or generated (`<product> layered_product`)
  <product>/<group>/<module>/      copy of moduleDirectory (module.def, load_list.txt, source/, resources/)
```

- `<module>` = the name in `module.def`'s header, **not** the project folder name.
- `<product>` = parameter `product`; defaults to the nearest ancestor `product.def`'s name, else
  `${project.artifactId}`. It ends up in the jar manifest (`owning_product`), so it matters.
- `<group>` = parameter `group`, default `modules`. Never `build` or `test`.
- Copy rather than symlink: portable, and the engine never writes into the source tree.
  Incremental copy (by mtime) comes later.

## The driver

Modelled on compat `build.sh` `write_driver` in compat mode: no source preloads, because the
released `majestik.jar` already holds the java_interop and jar-writer classes.

```magik
#% text_encoding = iso8859_1
_package user
_block
  majestik:runtime_driver.run("${builderPath}")
  _local builder << majestik:generic_builder.new("${compRoot}", "${libsDir}")
  _local m << builder.build_one("${moduleName}")
  _if m _isnt _unset
  _then
    sw:write_error("built ", m[:name], " -> ", m[:entries].default(sw:rope.new()).size, " entries")
    sw:write_error("MAJESTIK_BUILD_COMPLETE ${moduleName}")
  _endif
_endblock
$
```

The template lives in `src/main/resources/com/keronic/majestik/maven/engine/driver.magik.tmpl`.
Paths are escaped for Magik string literals. The driver's shape is fixed by the engine's
`generic_builder` contract; changing it means changing this template and `CompileMojo`.
Under 0014 the template gains one `load_module` call per dependency, placed before `build_one`.

## Output checks

The compile step fails unless all of the following hold:
1. the forked JVM exits 0;
2. the sentinel `MAJESTIK_BUILD_COMPLETE <module>` was printed;
3. `<libsDir>/<jar_base>.jar` exists, where `jar_base` is `defines_jar`, else the module name;
4. the module declares sources but the jar has no class entries: the engine checks this too, so we
   just report it clearly.

The plugin does not check fat-jar membership. Since Majestik 2026-12-22, the engine decides it from
`scripts/layer-manifest.txt` alone (the `ships_in_fat_jar` stanza is dead text; see [0018](decisions/0018-fat-jar-membership-is-the-engines.md)).

## Dependencies at compile and run time

Decided in [0012](decisions/0012-classpath-module-loading.md), amended for compile by
[0014](decisions/0014-compile-with-dependency-jars.md).

- **Compile:** the forked engine needs `majestik.jar` plus the dependency jars. Source-only `requires` need
  nothing more, but a dependency used at compile time does (the spike's case b: a method on a dependency's
  exemplar fails with `parser_error` without it). 0014 puts the dependency jars on the classpath and loads
  each one with `load_module` before the build. Implemented; covered by the
  `compile-time-dependency` IT.
- **Engine-provided modules:** the 15 modules inside `majestik.jar` (listed in its `module_manifest.txt`,
  read by `EngineModules`) map to no dependency. They are always present.
- **Run:** a per-jar dependency is loaded by `load_module`, which today finds the jar only beside the running
  `majestik.jar`. Until the engine task lands (classpath lookup, loud failure on a missing jar),
  `magik:assemble` copies `majestik.jar` and module jars into `target/magik-runtime/` with a `run.sh`.
  Run with `java -cp majestik.jar:<module jars> com.keronic.majestik.runtime.Main`.

## Converting an existing product

`magik:generate-poms` turns a Smallworld product tree into a Maven reactor ([0001](decisions/0001-one-pom-per-module.md)).
It runs without a project:

```sh
mvn com.keronic.majestik:magik-maven-plugin:<v>:generate-poms \
  -Dmagik.productDirectory=/path/to/product -Dmagik.groupId=com.example.sw
```

- **Aggregator.** `pom.xml` at the product root: packaging `pom`, a `majestik.engine.version` property every module
  inherits, the module list, and this plugin as an extension.
- **Modules.** One `pom.xml` per module at `<group>/<module>/`, packaging `magik-module`. Its Magik dependencies come
  from `requires` in module.def ([0003](decisions/0003-module-def-source-of-truth.md)), written with concrete versions,
  because check-dependencies compares resolved versions.
- **Skipped.** Groups named `build` or `test`, nested products (a group with its own `product.def`) and `*_test`
  modules. Each skip is logged with its reason; test modules belong in the sibling test project ([0015](decisions/0015-tests-in-sibling-project.md)).
- **module.def is not edited.** generate-poms does not inspect fat-jar membership ([0018](decisions/0018-fat-jar-membership-is-the-engines.md)).
- **Existing poms are kept.** `-Dmagik.overwrite=true` replaces them.
- **Other switches.** `-Dmagik.version` (default `1.0.0-SNAPSHOT`) and `-Dmagik.engineVersion`. The plugin
  configuration takes `moduleMappings` and `additionalProvidedModules`, as the dependency goals do.

Covered by the `generate-poms` IT. No archetype is planned for now; this goal covers the conversion case.

## Testing (0015/0016)

Implemented (`TestMojo`, `TestDrivers`, `TestResults`, `SurefireReport`, `CompiledBootstrap`, `MunitRelease`). With [0015](decisions/0015-tests-in-sibling-project.md) decided on 2026-11-24 and
[0016](decisions/0016-magik-test-packaging.md) proposed (implemented, awaiting confirmation):

- Tests live in a sibling `<module>_test` project, packaging `magik-test`.
- The test module is compiled through `generic_builder.module_source_files` and `magik_compiler`, not `build_one`,
  which skips `*_test` modules.
- munit comes from the engine release artifact `com.keronic.majestik:munit`, at the engine version of `majestik.jar`.
- `magik:test` runs in the `test` phase. Its transients are started with `run_transients`. A listener shipped by the
  plugin prints `RESULT` and `SUMMARY` lines, which are parsed into `target/surefire-reports/TEST-<module>.xml`.
- The build fails on failures, errors, a non-zero exit or a missing summary. `skipTests` and
  `maven.test.failure.ignore` are honoured.

The evidence is in the [munit spike](reports/2026-11-24-munit-test-spike.md). The engine gaps it found are listed in
[plan.md](plan.md#engine-gaps-candidate-tasks-not-filed).

## Engine contract (what we depend on)

| Engine surface | Stability | Notes |
|---|---|---|
| `com.keronic.majestik.runtime.Main <file.magik>` | public | the jar's Main-Class |
| `majestik:runtime_driver.run(path)` | used by every driver | |
| `majestik:generic_builder.new(comp_root, libs)` / `build_one(name)` | `classify_level=advanced` | the module record answers `[:name]`, `[:entries]` |
| `module_manifest.txt` inside `majestik.jar` | convention (jar format) | first tab-separated column is the module name; 15 rows in the current release |
| comp_root layout + product.def requirement | internal | covered by our integration tests |
| `generic_builder` load-list grammar | documented in the engine | the root list resolves entries relative to its own directory, not `source/`; `LoadList` follows this. The builder's comment says otherwise: candidate engine doc fix |
| `sw_module_manager.load_module` finds jars beside the running `majestik.jar` only | engine defect, engine task 14380 drafted | see [0012](decisions/0012-classpath-module-loading.md) |
| `load_module` registration reads `module_manifest.txt` from classpath jars | observed (compile-time spike) | a dependency jar must be on `-cp` to be registered; see [0014](decisions/0014-compile-with-dependency-jars.md) |
| `MAJESTIK_BUILD_COMPLETE` sentinel | convention (compat `build.sh`) | we print it ourselves in the driver |

The internal rows are candidates for supported engine entry points. The spike recorded the evidence in
[the dependency-loading report](reports/2026-11-21-dependency-loading-spike.md) and
[the compile-time report](reports/2026-11-21-compile-time-dependency-spike.md).
