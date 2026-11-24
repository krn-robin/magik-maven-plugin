---
type: Decision
title: "0012 Classpath module loading and the compile classpath"
description: Accepted — compile needs only the module's own sources, so the fork runs with majestik.jar alone. Per-jar dependency modules are loaded at runtime by an engine task that searches every classpath entry and fails loudly; the plugin's magik:assemble goal is a stopgap until then.
tags: [decision, engine, dependencies, classpath, runtime]
timestamp: 2026-11-21T21:00:00+01:00
status: accepted
amended_by: 0014-compile-with-dependency-jars.md
supersedes: 0008-prebuilt-dependency-compilation.md
resource: ../reports/2026-11-21-dependency-loading-spike.md
---

# 0012 Classpath module loading and the compile classpath

> Point 2 of the decision, the compile classpath, is replaced by [0014](0014-compile-with-dependency-jars.md).

## Context

[0008](0008-prebuilt-dependency-compilation.md) asked how to compile a module whose required modules
are only available as prebuilt per-jar modules, and whether putting those jars on the classpath is
enough. The [dependency-loading spike](../reports/2026-11-21-dependency-loading-spike.md) answered
both halves:

- **Compile needs only the module's own sources.** `generic_builder.build_one("foo")` produced an
  identical `foo.jar` with `bar.jar` absent, on the classpath, in comp_root, or preloaded. Dependencies
  that are only needed at run time do not need to be present at compile time. Not tested: dependencies
  needed at compile time (macros, constants folded from another module).
- **Runtime does not load per-jar modules from the classpath.** Main's boot loop skips per-jar module
  jars, and `load_module` only looks for `<jar_base>.jar` next to the `majestik.jar` that is running.
  A jar anywhere else is not found, yet `load_module` answers `True` and nothing is defined. That is a
  silent no-op, and it is an engine defect. Running `foo` against `bar` therefore works only when
  `bar.jar` sits beside `majestik.jar` and `load_module` is called.

## Decision

1. **Engine task 14380** (`~/src/majestik/tasks/tasks/task14380-load-module-finds-classpath-module-jars.md`, draft). The engine loads a per-jar module from any classpath entry: when
   `load_module` is asked for a module whose jar is on the classpath, it finds that jar. If the jar
   cannot be found, `load_module` raises instead of answering `True`. The task file is being drafted
   under `~/src/majestik/tasks/tasks/`. The engine repo process applies ([AGENTS.md](../../AGENTS.md)).
   - The engine must **not** search `~/.m2`. That directory is Maven's relocatable cache. Version
     resolution belongs to the build tool, and searching the cache would couple the engine to Maven.
2. **Plugin compile forks with `majestik.jar` only.** `magik:compile` runs
   `java -cp majestik.jar com.keronic.majestik.runtime.Main driver.magik`. No dependency jars are put
   on the compile classpath. This is already how `CompileMojo` works.
3. **Stopgap goal `magik:assemble`.** It copies `majestik.jar` and the module jars into
   `target/magik-runtime/` and writes a `run.sh` that starts the engine with them colocated. This lets
   a built application run before the engine task lands. Once the engine fix is pinned, the goal is
   either dropped or kept as a distribution goal. Decide at that point.

## Consequences

- The compile path stays simple and needs no runtime knowledge. Dependency resolution at compile time
  is not required for source-only `requires`.
- Until the engine task lands, anything that loads a dependency module at runtime must colocate its
  jar with `majestik.jar`. `magik:assemble` does that. Any other layout risks a silent no-op.
- Compile-time dependencies (macros, constants) remain untested. Add a spike case before relying on them.
- Supersedes [0008](0008-prebuilt-dependency-compilation.md). Its option 1 (classpath alone) is ruled
  out by the spike. Option 2 (driver preload) is not recommended. This record takes option 3 in a narrower
  form: the engine change is a classpath lookup with loud failure, not a new builder entry point.

## Alternatives considered

- **Classpath alone** (0008 option 1): rejected. `load_module` does not find jars off the `majestik.jar`
  directory, and Main skips them at launch.
- **Driver preloads each dependency** (0008 option 2): rejected. It works only when the jars are colocated,
  and it reports success when they are not.
- **Search `~/.m2` in the engine**: rejected, see decision 1.
- **Builder entry point that takes a module list** (0008 option 3 as first written): deferred. The
  classpath lookup fixes the runtime gap without a new build-time API, and the compile path needs none.
