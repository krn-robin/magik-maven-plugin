---
type: Decision
title: "0003 module.def is the dependency source of truth"
description: The `requires` section of module.def is authoritative; Maven <dependencies> are derived from it, never edited independently.
tags: [decision, dependencies]
timestamp: 2026-11-21T18:00:00+01:00
status: accepted
resource: ../architecture.md
---

# 0003 module.def is the dependency source of truth

## Context

`module.def` `requires` lists SW module names without versions. Maven needs `<dependencies>`
with coordinates to resolve the dependency jars. Keeping both lists by hand means they drift.

## Decision

`requires` is authoritative. Maven dependencies for Magik modules are **derived** from it
(mechanism: [0004](0004-sync-goal-rewrites-pom.md)). Non-Magik dependencies (plain Java jars a
module uses through Java interop) are still declared by hand in the pom. The plugin leaves them
alone.

## Name → coordinate mapping

To derive dependencies we must map a module name to Maven coordinates:

1. Modules provided by the engine (inside `majestik.jar`, e.g. `runtime`, `sw_kernel` modules)
   map to **no dependency**. They're always on the classpath. The plugin needs the list of modules
   the engine provides. Open item: read it from the engine artifact (manifest or
   `compiledBootstrap.list`) or have the engine release publish it. See [plan](../plan.md) phase 0.
2. Explicit `<moduleMappings>` in plugin configuration (`module name → groupId:artifactId[:version]`).
3. Default: `${defaultGroupId}:<module_name>`, version managed by `dependencyManagement` / a BOM,
   or `${project.version}` inside the same reactor.

An unmapped name is a build error. The plugin never guesses silently.

## Alternatives considered

- Pom as source of truth plus validation: rejected; two lists to edit.
- Pom only, ignoring `requires`: rejected; breaks parity with Smallworld.
