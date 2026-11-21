---
type: Reference
title: Architecture
description: How magik-maven-plugin turns one SW Magik module into a Majestik jar — lifecycle, components, comp_root staging, the generated engine driver, dependency derivation, the classpath loading model, and the engine contract it relies on.
tags: [architecture, maven, engine]
timestamp: 2026-11-21T21:20:00+01:00
resource: ../src/main/java/com/keronic/majestik/maven
---

# Architecture

## In one picture

```
 pom.xml (packaging magik-module)          module dir (moduleDirectory, default basedir)
   │  dependencies <type>magik-module</type>   │  module.def  load_list.txt  source/  resources/
   ▼                                           ▼
 validate ── check-dependencies ── ModuleDef.parse(requires)  ⇄  pom Magik deps   (fail on drift)
 compile ─── compile ─┬─ EngineResolver  → majestik.jar + generic_builder.magik  (~/.m2, by engineVersion)
                      ├─ CompRootStager  → target/magik/comp_root/<product>/product.def
                      │                                        /<product>/<group>/<module>/…
                      ├─ DriverWriter    → target/magik/driver.magik
                      └─ EngineLauncher  → java -cp majestik.jar com.keronic.majestik.runtime.Main driver.magik
                                            ⇒ target/magik/libs/<jar_base>.jar   (+ MAJESTIK_BUILD_COMPLETE sentinel)
 package ─── package-module ── copy to target/${finalName}.jar, project.getArtifact().setFile(…)
 install/deploy ── standard plugins
```

`mvn magik:sync-dependencies` (no lifecycle binding) rewrites the pom's Magik deps from `requires`.
`mvn magik:assemble` (in progress) is a stopgap for running a built module with its dependencies; see
[Dependencies at compile and run time](#dependencies-at-compile-and-run-time).

## Components (`com.keronic.majestik.maven`)

| Package | Class | Responsibility |
|---|---|---|
| `mojo` | `CompileMojo` | Orchestrates staging, driver generation, the forked engine run, and output checks |
| `mojo` | `PackageModuleMojo` | Sets the engine-written jar as the project's main artifact |
| `mojo` | `CheckDependenciesMojo` | Fails on drift between `requires` and the pom's `magik-module` deps ([0004](decisions/0004-sync-goal-rewrites-pom.md)) |
| `mojo` | `SyncDependenciesMojo` | Rewrites the pom's `magik-module` deps, keeping formatting |
| `mojo` | `AbstractDependencyMojo` | Shared parameters and logic for the two dependency goals: derives wanted deps from `requires`, compares with the pom |
| `mojo` | `AssembleMojo` | (in progress) Copies `majestik.jar` and module jars into `target/magik-runtime/` with a `run.sh` ([0012](decisions/0012-classpath-module-loading.md), stopgap) |
| `moduledef` | `ModuleDef` | Java parser for the `module.def` subset: header (name, version), `requires`, `defines_jar`, `ships_in_fat_jar`, other sections kept raw |
| `deps` | `ModuleCoordinates` | module name → GAV mapping: engine-provided (skipped), explicit mappings, default groupId ([0003](decisions/0003-module-def-source-of-truth.md)) |
| `deps` | `Coordinate` | groupId, artifactId and optional version of one dependency |
| `deps` | `PomScanner` | Minimal, position-tracking scanner over `pom.xml` text, used by the editor |
| `deps` | `PomDependencyEditor` | Formatting-preserving edit of the project-level Magik `<dependency>` entries ([0004](decisions/0004-sync-goal-rewrites-pom.md)) |
| `deps` | `UnmappedModuleException` | Thrown when a `requires` name has no mapping and is not engine-provided. The build fails; the plugin never guesses |
| `engine` | `EngineResolver` | Resolves the `majestik` jar and the `builder` zip for `engineVersion` through Maven Resolver, extracts the builder and checks `ENGINE.sha256` ([0005](decisions/0005-engine-as-maven-artifact.md), [0013](decisions/0013-engine-version-scheme.md)) |
| `engine` | `EngineArtifacts` | Record of a resolved release: version, `majestik.jar` path, builder path |
| `engine` | `EngineModules` | Reads the engine-provided module names from `module_manifest.txt` inside `majestik.jar` ([0003](decisions/0003-module-def-source-of-truth.md)) |
| `engine` | `EngineResolutionException` | Engine release cannot be resolved or extracted. The message points to `scripts/install-engine-release.sh` |
| `engine` | `CompRootStager` | Builds the fake comp_root the engine's discovery expects |
| `engine` | `DriverWriter` | Renders the `.magik` driver from `driver.magik.tmpl` |
| `engine` | `EngineLauncher` | Forks the JVM (the one running the plugin), streams output into the log, checks exit code and sentinel ([0010](decisions/0010-forked-jvm-driver.md)) |
| `engine` | `EngineFailureException` | The forked engine exited non-zero or did not print the completion sentinel |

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

## Output checks

The compile step fails unless all of the following hold:
1. the forked JVM exits 0;
2. the sentinel `MAJESTIK_BUILD_COMPLETE <module>` was printed;
3. `<libsDir>/<jar_base>.jar` exists, where `jar_base` is `defines_jar`, else the module name;
4. the module declares sources but the jar has no class entries: the engine checks this too, so we
   just report it clearly.

A module with `ships_in_fat_jar` not `false` is rejected up front (the engine's default is true, and
`ships_in_fat_jar true` means "part of `majestik.jar`", which only makes sense inside the engine repo).

## Dependencies at compile and run time

Decided in [0012](decisions/0012-classpath-module-loading.md).

- **Compile:** the forked engine runs with `majestik.jar` alone on the classpath. The builder compiles a
  module from its own sources. Dependency jars are not needed, as the spike showed for source-only
  `requires`. Compile-time-needed dependencies (macros, constants) are untested.
- **Engine-provided modules:** the 15 modules inside `majestik.jar` (listed in its `module_manifest.txt`,
  read by `EngineModules`) map to no dependency. They are always present.
- **Run:** a per-jar dependency is loaded by `load_module`, which today finds the jar only beside the running
  `majestik.jar`. Until the engine task lands (classpath lookup, loud failure on a missing jar),
  `magik:assemble` copies `majestik.jar` and module jars into `target/magik-runtime/` with a `run.sh`.
  Run with `java -cp majestik.jar:<module jars> com.keronic.majestik.runtime.Main`.

## Engine contract (what we depend on)

| Engine surface | Stability | Notes |
|---|---|---|
| `com.keronic.majestik.runtime.Main <file.magik>` | public | the jar's Main-Class |
| `majestik:runtime_driver.run(path)` | used by every driver | |
| `majestik:generic_builder.new(comp_root, libs)` / `build_one(name)` | `classify_level=advanced` | the module record answers `[:name]`, `[:entries]` |
| `module_manifest.txt` inside `majestik.jar` | convention (jar format) | first tab-separated column is the module name; 15 rows in the current release |
| comp_root layout + product.def requirement | internal | covered by our integration tests |
| `sw_module_manager.load_module` finds jars beside the running `majestik.jar` only | engine defect, fix in progress | see [0012](decisions/0012-classpath-module-loading.md) |
| `MAJESTIK_BUILD_COMPLETE` sentinel | convention (compat `build.sh`) | we print it ourselves in the driver |

The internal rows are candidates for supported engine entry points. The spike recorded the evidence in
[the report](reports/2026-11-21-dependency-loading-spike.md).
