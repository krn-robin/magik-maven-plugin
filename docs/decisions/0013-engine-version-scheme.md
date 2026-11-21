---
type: Decision
title: "0013 Engine version scheme and builder artifact"
description: Proposed — engine release versions are derived from PROVENANCE engine_tag as YYYY.MM.DD.N, installed into ~/.m2 by scripts/install-engine-release.sh until the engine publishes, with the builder zip under classifier builder and checksums verified against ENGINE.sha256.
tags: [decision, engine, release, versioning]
timestamp: 2026-11-21T21:10:00+01:00
status: proposed
resource: ../../scripts/install-engine-release.sh
---

# 0013 Engine version scheme and builder artifact

## Context

[0005](0005-engine-as-maven-artifact.md) resolves the engine as Maven artifacts, but nothing is published
to a Maven repository yet. An engine release directory (`engine-release.sh` output) carries a
`PROVENANCE` file with an `engine_tag` such as `gated-green-engine-2026-11-18-3`, an `ENGINE.sha256`
file, `majestik.jar`, `munit-1.jar` and `generic_builder.magik`. The plugin needs a version string
that is stable, sortable, and traceable back to the engine tag.

## Decision

1. **Version from the engine tag.** The release version is derived from `PROVENANCE` `engine_tag`:
   `gated-green-engine-YYYY-MM-DD-N` becomes `YYYY.MM.DD.N`. The first release installed this way is
   `2026.11.18.3`, which is the default `majestik.engine.version` in `pom.xml`.
2. **Installed by `scripts/install-engine-release.sh <release-dir> [version]`** until the engine publishes
   to a Maven repository. The script derives the version when none is given and fails if the tag does
   not match the pattern. It installs:
   - `com.keronic.majestik:majestik:<version>` (jar) from `majestik.jar`,
   - `com.keronic.majestik:majestik:<version>:zip:builder` from a zip built by the script,
   - `com.keronic.majestik:munit:<version>` (jar) from `munit-1.jar`.
3. **Builder zip classifier `builder`.** The zip holds `generic_builder.magik`, `PROVENANCE` and
   `ENGINE.sha256` at its root. The plugin's `EngineResolver` extracts the builder from it.
4. **Checksums.** Before install, the script verifies every line of `ENGINE.sha256` against the files it
   names. At resolution time, `EngineResolver` verifies `majestik.jar` and `generic_builder.magik`
   against the `ENGINE.sha256` inside the builder zip, when that file is present.
5. **Engine publishes later.** When the engine publishes these artifacts itself, the same coordinates and
   version scheme apply, and the install script is retired.

## Consequences

- A plugin version pins an engine version through `majestik.engine.version`. Users override it with
  `-Dmagik.engineVersion=<version>`.
- Two engine releases on the same day get different `N`, so the version sorts by date and then by build.
- Builds that use an uninstalled version fail with the message pointing to the install script.
- The checksum check guards against a corrupted or edited release directory. It is not a signature.

## Alternatives considered

- Semantic versions chosen by hand: rejected; they would drift from the engine tag and need a second mapping.
