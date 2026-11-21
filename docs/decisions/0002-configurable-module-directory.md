---
type: Decision
title: "0002 Configurable module directory"
description: The SW module directory (module.def + source/) is a plugin parameter defaulting to the project basedir, so the SW layout stays loadable by real Smallworld.
tags: [decision, project-shape, layout]
timestamp: 2026-11-21T18:00:00+01:00
status: accepted
resource: ../architecture.md
---

# 0002 Configurable module directory

## Context

Smallworld and the engine's `generic_builder` both read `<module>/module.def`,
`<module>/load_list.txt` and `<module>/source/load_list.txt` relative to the module root.
Moving them to a Maven-style `src/main/magik` breaks loading in Smallworld. Some teams still
want that layout.

## Decision

Parameter `moduleDirectory` (property `magik.moduleDirectory`) defaults to `${basedir}`.
So by default `pom.xml` sits next to `module.def`. Any other directory, such as `src/main/magik`,
can be configured.

## Consequences

- The plugin never assumes `basedir == module root`. All paths resolve through `moduleDirectory`.
- The module's directory name must equal the module name from `module.def`. That's because the
  engine's discovery uses the directory name. The staging step (see [architecture](../architecture.md))
  handles this, so the project folder itself may be named anything.
- `resources/` beside `module.def` is picked up the same way the engine does.
