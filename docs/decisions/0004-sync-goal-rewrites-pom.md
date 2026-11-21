---
type: Decision
title: "0004 Sync goal rewrites the pom, compile checks it"
description: A `magik:sync-dependencies` goal rewrites pom.xml <dependencies> from module.def; a validate-phase check fails the build on drift.
tags: [decision, dependencies, goals]
timestamp: 2026-11-21T18:00:00+01:00
status: accepted
resource: ../../src/main/java/com/keronic/majestik/maven/mojo/SyncDependenciesMojo.java
---

# 0004 Sync goal rewrites the pom, compile checks it

## Context

Given [0003](0003-module-def-source-of-truth.md), Maven dependencies come from `requires`.
They can be written into `pom.xml`, or injected at build time by a Maven core extension.

## Decision

- **`magik:sync-dependencies`** (run from the command line, no lifecycle binding) rewrites the
  Magik-module part of `<dependencies>` in `pom.xml`. It keeps formatting and comments and leaves
  non-Magik dependencies alone. Magik dependencies are recognised by type `magik-module`
  (see [0006](0006-custom-packaging.md)).
- **`magik:check-dependencies`** is bound to `validate` in the `magik-module` lifecycle. It fails
  the build when the pom's Magik dependencies and `requires` disagree. The error message says to
  run `mvn magik:sync-dependencies`.

## Consequences

- The dependency graph is in git and visible to IDEs and to `mvn dependency:tree`.
- One extra command whenever `requires` changes. The check catches anyone who forgets.
- Rewriting XML while keeping its formatting needs care: edit the text (StAX/DOM with position
  tracking), don't re-serialise the model.

## Alternatives considered

- A Maven core extension that injects dependencies: rejected; less transparent, weak IDE support,
  more moving parts.
