---
type: Decision
title: "0005 Engine consumed as Maven artifacts"
description: The plugin resolves the Majestik engine (majestik.jar, its matching generic_builder, later munit) as versioned Maven artifacts rather than a local path.
tags: [decision, engine, release]
timestamp: 2026-11-21T18:00:00+01:00
status: accepted
resource: ../architecture.md
---

# 0005 Engine consumed as Maven artifacts

## Context

An engine release (`./scripts/engine-release.sh`) is a directory: `majestik.jar`, `munit-1.jar`,
`.sha256`, `PROVENANCE`, keys, and the builder `generic_builder.magik`. Compat commits these and
pins them. The builder must match the jar's version. Nothing is published to a Maven repository
today.

## Decision

The engine is published as Maven artifacts, and the plugin resolves them by version:

| Artifact (proposed coordinates) | Content |
|---|---|
| `com.keronic.majestik:majestik:<v>` | `majestik.jar` |
| `com.keronic.majestik:majestik:<v>:zip:builder` | `generic_builder.magik`. No other preloads: compat's driver in compat mode shows the released jar already holds the java_interop and jar-writer classes |
| `com.keronic.majestik:munit:<v>` | `munit-1.jar` (used once tests land, [0007](0007-tests-deferred.md)) |

The plugin parameter `engineVersion` picks the release. By default it's the version the plugin
itself was built against, so a plugin version pins an engine version.

## Consequences

- Needs an engine-side step: a deploy script that publishes an `engine-release.sh` output (with
  `PROVENANCE` in the pom or as an attached file). That's an engine task, done under the engine's
  process. Until it exists, `mvn install:install-file` from a release directory is the documented
  workaround (plan phase 0).
- Reproducible and cached through `~/.m2`. Builds don't depend on local paths.
- A local `engineHome` override for engine developers can be added later if needed. It's out of
  scope now.
