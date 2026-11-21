---
type: Decision
title: "0008 Compiling against prebuilt dependency jars"
description: Open — how to compile one module when its required Magik modules are only available as already-built jars; spike first, then fix in the engine or the plugin.
tags: [decision, engine, dependencies, spike]
timestamp: 2026-11-21T18:00:00+01:00
status: superseded
superseded_by: 0012-classpath-module-loading.md
resource: ../plan.md
---

> Superseded by [0012 Classpath module loading](0012-classpath-module-loading.md).

# 0008 Compiling against prebuilt dependency jars

## Context

`generic_builder.build_one(name)` (engine `majestik/build/source/generic_builder.magik`):

- discovers every module under `comp_root`, sorts them by `requires`, and
- for each transitive dependency **found under `comp_root`**, recompiles its sources in memory
  (`load_sources_only`) so its exemplars exist before the target compiles;
- **silently skips** dependencies not found under `comp_root`. That's fine for compat today,
  because those dependencies are inside `majestik.jar`.

The plugin stages only the target module. A dependency on another per-jar module (say `foo`
requires `bar`, which comes from `bar.jar` in `~/.m2`) is therefore skipped. Unless the runtime
registers `bar.jar` just by having it on the JVM classpath, `foo` compiles against an image that
lacks `bar`. Engine per-jar jars do run from the classpath
(`java -cp majestik.jar:munit-1.jar …Main`), so the runtime probably boots them. That's the
hypothesis to test.

## Options

1. **Classpath is enough**: fork the JVM with `majestik.jar` plus the dependency jars, and the
   runtime boots their `compiledBootstrap.list`. No change needed.
2. **Plugin workaround**: the generated driver explicitly runs each dependency jar's bootstrap
   before `build_one`. It relies on engine internals.
3. **Engine entry point**: e.g. `generic_builder.build_module_against_classpath(module_dir,
   out_jar)`, delivered through the engine task process and release. One supported builder, no drift.

## Decision

Not decided. Plan phase 0 runs a spike with two hand-made modules, `bar` (per-jar) and `foo`
(requires bar, calls a bar method at load and at runtime). It also answers:
does `build_one` with only `foo` staged produce a working `foo.jar`? Does the target's manifest
`Require-*`/import data need dependency jars present? Is compile-time reference to bar exemplars
needed at all, or only at runtime?

Write the result as a report and supersede this record with the chosen option.
