---
type: Decision
title: "0014 Compile with dependency jars"
description: Accepted - the compile fork gets majestik.jar and the resolved magik-module dependency jars, and the driver loads each dependency before building. Amends the compile classpath of 0012; the runtime decisions of 0012 stand.
tags: [decision, engine, dependencies, classpath, compile]
timestamp: 2026-11-24T10:00:00+01:00
status: accepted
amends: 0012-classpath-module-loading.md
resource: ../reports/2026-11-21-compile-time-dependency-spike.md
---

# 0014 Compile with dependency jars

## Context

[0012](0012-classpath-module-loading.md) decided that `magik:compile` forks with `majestik.jar` alone. The
first spike showed that a module's dependency is not needed to build it when the module only names the
dependency in `requires` and uses it at run time. Compile-time use of a dependency was not tested.

The [compile-time dependency spike](../reports/2026-11-21-compile-time-dependency-spike.md) tested it with five
shapes of `foo` that use `bar`:

- A method definition on a dependency's exemplar (`_method spike_bar.extra()`) fails to build without the
  dependency, with `parser_error`. The failure is loud.
- A constant, a subclass of a dependency's exemplar, a dependency's package and a dependency's condition all
  build without the dependency. Their jars are identical to the control build, modulo class numbering.
- Loading the dependency with `load_module` works only when its jar is on the fork's `-cp` (the boot
  registration reads `module_manifest.txt` from classpath jars) and sits beside a copy of `majestik.jar` (the
  load looks only there). A copy of `majestik.jar` alone on `-cp` fails with `sw_module_no_such_module`.

So a compile needs the dependency's compiled jar loaded, not its sources.

## Decision

This amends the compile classpath in point 2 of [0012](0012-classpath-module-loading.md). Its points 1 (engine
task 14380) and 3 (the `magik:assemble` stopgap) stand unchanged.

1. `CompileMojo` copies `majestik.jar` and the resolved `magik-module` dependency jars, transitively, into
   `<work>/engine-libs/`. Each module jar is named by its `Bundle-Name`, the name `load_module` looks for.
2. The forked engine gets all of them on `-cp`, so the registration sees the dependency jars and the load finds
   them beside `majestik.jar`.
3. The generated driver calls `load_module` for each dependency before `build_one`.
4. The build stamp ([architecture](../architecture.md#incremental-build)) includes the dependency jar hashes, so a
   changed dependency rebuilds the module.

Once engine task 14380 lands (classpath lookup), the copy step can go: `-cp` with the Maven-resolved jars and
`load_module` is expected to be enough. The engine still must not search `~/.m2` (0012).

Status: implemented and verified (2026-11-24). `EngineLibs` stages the jars, the driver preloads each dependency
with `sw:sw_module_manager.load_module`, and the `compile-time-dependency` IT failed before the change with the
spike's `parser_error` and passes after it.

## Consequences

- A dependency's jar must be built before the module is compiled. In a reactor this follows from the Maven
  dependency order, as in the `reactor-deps` IT.
- Engine-provided modules (the 15 inside `majestik.jar`) are not copied. They map to no dependency.
- Dependencies used only at run time are copied as well. The copy is larger, but the compile still succeeds
  without the dependency's sources.
- The evidence covers one dependency with one feature per shape. The plugin needs its own integration test
  before this decision counts as verified.

## Alternatives considered

- **Keep the compile classpath as majestik.jar alone** (0012 as written): rejected. A module that defines a method
  on a dependency's exemplar cannot be built at all.
- **Copy `majestik.jar` with the dependency jars and add nothing else**: rejected by the spike. The dependency is
  not registered, and the load fails with `sw_module_no_such_module`.
- **Search `~/.m2` in the engine**: rejected for the same reason as in 0012.
