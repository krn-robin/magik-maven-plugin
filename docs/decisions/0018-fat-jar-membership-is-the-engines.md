---
type: Decision
title: "0018 Fat-jar membership is decided by the engine"
description: Proposed - the plugin no longer checks module.def for ships_in_fat_jar. Majestik decides fat-jar membership from scripts/layer-manifest.txt alone, so the plugin needs an engine entry point that declares a module's layer before per-module compile works on the new engine.
tags: [decision, engine, fat-jar, module-def, layer]
timestamp: 2026-12-22T12:00:00+01:00
status: proposed
resource: ../../src/main/java/com/keronic/majestik/maven/engine/CompRootStager.java
---

# 0018 Fat-jar membership is decided by the engine

## Context

Until now the plugin rejected any module whose `module.def` did not say `ships_in_fat_jar false`. The stanza
meant "this module goes into `majestik.jar`", which the plugin could not build.

On 2026-12-22 Majestik moved that decision out of `module.def`. The builder reads
`scripts/layer-manifest.txt`: an `engine`-layer module goes into `majestik.jar`, a `compat`-layer module gets
its own jar, and a module matching no row fails the build. The `ships_in_fat_jar`, `target` and `bundle_name`
stanzas are forbidden dead text.

## Decision

- The plugin does not read or enforce `ships_in_fat_jar`. `CompRootStager`, `GeneratePomsMojo` and
  `ModuleDef` no longer check it, and the `fat-jar-rejected` IT is removed.
- Per-module compile is the plugin's only mode, so the plugin needs the engine to build a module as its own jar.
  That requires an engine entry point that declares the module's layer for one build (the plugin must not write
  the engine's `scripts/layer-manifest.txt` itself; AGENTS.md forbids depending on engine internals).
- Until that entry point exists, the plugin stays pinned to the engine that still honours `ships_in_fat_jar`
  (2026.11.18.3). The ITs keep their `ships_in_fat_jar false` fixtures for that reason.

## Consequences

- On the pinned engine, a module with no `ships_in_fat_jar false` is built into `majestik.jar`, so the compile
  fails with "Engine did not produce the module jar" instead of the old up-front message.
- The engine gap is listed in [plan.md](../plan.md#engine-gaps-candidate-tasks-not-filed). It is not filed.

## Status

Proposed. Open: the engine entry point, and whether the plugin re-pins once a release that builds per-module
jars exists ([0013](0013-engine-version-scheme.md)).

Engine side (reported 2026-12-22): `generic_builder.build_one` builds a single target without
`scripts/layer-manifest.txt` as a non-fat module with its own jar, refuses `majestik/vm/` and `sw_kernel/`
targets, and keeps the manifest rules when a manifest exists. Uncommitted, and not yet run.

Tested 2026-12-22 with a local snapshot (`2026.12.22-local`, `2026.12.22-local-nb`): the munit build fails for
every module with `Undefined global: generic_builder`, both with the release builder and with the current source
builder. The checkout's `majestik.jar` also fails its own smoke driver. The plugin is therefore not pinned to a
snapshot; it stays on `2026.11.18.3` until a bootable engine with the entry point is released.
