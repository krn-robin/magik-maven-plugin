---
type: Reference
title: magik-maven-plugin AGENTS.md
description: Identity, build, layout and working rules for the Maven plugin that compiles Smallworld-style Magik modules to Majestik jars using the Majestik engine.
tags: [maven, plugin, majestik, agents]
timestamp: 2026-11-24T17:00:00+01:00
resource: pom.xml
---

# AGENTS.md (magik-maven-plugin)

A Maven plugin that compiles **one Smallworld (SW) Magik module per Maven project** into a
Majestik module jar. The jar has a `Magik-Module: true` manifest and a `compiledBootstrap.list`,
and runs with `java -cp majestik.jar:<module jars> com.keronic.majestik.runtime.Main`.
Compilation is done by the **Majestik engine** (`~/src/majestik/engine`, consumed as a pinned
Maven artifact). This plugin only orchestrates: it stages the module, generates a Magik driver,
runs it in a forked JVM, and wires the result into the Maven lifecycle.

Java 25. Maven 3 plugin API (`maven-plugin-api` 3.9.x), so it runs on Maven 3.9 and on Maven 4.

## Build & test

| Command | Purpose |
|---|---|
| `mvn verify` | Compile, unit-test and package the plugin |
| `mvn install` | Install the plugin into `~/.m2` so sample projects can use it |
| `mvn -Prun-its verify` | Integration tests under `src/it/` (maven-invoker; wired in plan phase 2) |
| `scripts/install-engine-release.sh <release-dir>` | Installs an engine release into `~/.m2` (`majestik` jar, `builder` zip, `munit`). Interim until the engine publishes; see [0013](docs/decisions/0013-engine-version-scheme.md) |
| `mvn -Dbuild.dir=target-x verify` | Tip: use a separate build directory so parallel builds in one checkout don't share `target/` (also applies to `-Prun-its`) |

Running the engine directly (useful while you work on the spike):
`java -jar <majestik.jar> <driver.magik>`; debug flag `-Dmagik.debug.throw=true`.

## Layout

```
pom.xml                                   plugin build (packaging maven-plugin)
src/main/java/com/keronic/majestik/maven/
  mojo/        goals: compile, package-module, check-dependencies, sync-dependencies, generate-poms
  moduledef/   Java parser for module.def (header, requires, sections)
  engine/      engine resolution, comp_root staging, driver generation, forked JVM launch
  generate/    product scan and pom templates for generate-poms
src/main/resources/META-INF/plexus/components.xml   `magik-module` packaging + lifecycle
src/main/resources-filtered/                        values filtered at build time (defaults.properties: engine and plugin version)
src/test/java/                            unit tests (JUnit 5)
src/it/                                   invoker integration-test projects (sample SW modules)
docs/                                     OKF bundle: decisions, architecture, plan
```

## Rules

- **Docs are OKF** ([Open Knowledge Format](https://github.com/GoogleCloudPlatform/knowledge-catalog/blob/main/okf/SPEC.md)):
  every non-reserved `.md` under `docs/` starts with YAML frontmatter that has a required `type`,
  plus `title`, `description`, `tags`, `timestamp` (ISO 8601) and `resource`. `index.md` (a listing)
  and `log.md` (newest-first, grouped by date) are reserved. Add every new doc to its directory's
  `index.md` and record it in [docs/log.md](docs/log.md). Bump `timestamp` on substantial edits.
- **Decisions** live in [docs/decisions/](docs/decisions/index.md), one `type: Decision` file each,
  numbered `NNNN-slug.md`, with `status:` one of `accepted`, `proposed`, `open`, `superseded`.
  Don't change an accepted decision in place. Write a new one that supersedes it.
- **The engine is the only compiler.** Never reimplement Magik compilation, load-list walking or
  jar writing in Java. If the engine lacks an entry point we need, record it as an engine gap
  (see [0012](docs/decisions/0012-classpath-module-loading.md)). Don't paper over it
  with knowledge of engine internals.
- **Keep the engine version and builder in lockstep.** The driver must load the
  `generic_builder.magik` that belongs to the resolved `majestik.jar` version, never one from a
  source checkout.
- **Don't modify the `module.def` / `load_list.txt` format.** The module directory must still load
  in a real Smallworld session.
- Engine repo process (task branches, gates, pinned releases) applies to any engine change. See
  `~/src/majestik/engine/AGENTS.md`. Don't push to the engine from here.

## Key docs

- [Architecture](docs/architecture.md): components, data flow, the generated driver.
- [Plan](docs/plan.md): phased delivery, starting with the spike.
- [Decisions](docs/decisions/index.md): what was decided, and why.
