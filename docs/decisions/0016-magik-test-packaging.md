---
type: Decision
title: "0016 Magik test packaging and the magik:test goal"
description: Proposed - a magik-test packaging for the sibling _test project, with the lifecycle, munit taken from the engine release artifact, results written as Surefire XML, and failure rules. Implemented; awaiting confirmation.
tags: [decision, testing, munit, lifecycle, magik-test]
timestamp: 2026-11-24T16:30:00+01:00
status: proposed
resource: ../reports/2026-11-24-munit-test-spike.md
---

# 0016 Magik test packaging and the `magik:test` goal

> Status note: implemented on 2026-11-24 and covered by the `munit-tests`, `munit-failing` and `munit-failure-ignore` ITs. Still `proposed` until confirmed.

## Context

[0015](0015-tests-in-sibling-project.md) puts tests in a sibling `<module>_test` project. The munit spike
([report](../reports/2026-11-24-munit-test-spike.md)) showed how to compile such a module, how to run its
transients, and how to turn munit's output into a verdict. This decision sets how the plugin packages and runs it.

## Decision

1. **Packaging `magik-test`.** A test project uses the packaging `magik-test`, alongside `magik-module`. The
   lifecycle is:
   - `check-dependencies`, the same drift check as for a module;
   - `compile`, through a test-compile driver. It stages the `_test` module and compiles it with
     `module_source_files` and `magik_compiler`, not `build_one`;
   - `magik:test` in the `test` phase;
   - `package`, which writes the test jar;
   - `install` and `deploy`, with maven-install-plugin and maven-deploy-plugin pinned to 3.1.3 as for `magik-module`.
2. **munit comes from the engine release.** The test runner depends on the artifact `com.keronic.majestik:munit`,
   resolved at the same engine version as `majestik.jar` ([0005](0005-engine-as-maven-artifact.md),
   [0013](0013-engine-version-scheme.md)). The plugin never bundles munit.
3. **Results.** `magik:test` writes `target/surefire-reports/TEST-<module>.xml` in Surefire's format. The results come
   from a Magik listener template that the plugin ships. It prints `RESULT` lines per test, a `SUMMARY` line and a
   completion sentinel. The plugin parses these into the XML.
4. **Failure.** The goal fails the build when any of these holds: the fork exits non-zero; the completion sentinel
   or the `SUMMARY` line is missing; `failures + errors > 0`. A crashed run therefore never reads as green.
5. **Switches.** The goal honours `skipTests` and `maven.test.failure.ignore`, with their usual Maven meaning.

## Consequences

- The module's `magik-module` lifecycle is unchanged. A `magik-test` project is a separate packaging.
- The listener template and its parser are plugin code. The engine stays the only compiler and runner
  ([AGENTS.md](../../AGENTS.md)); the plugin only reads what the engine prints.
- Until the engine gaps in the spike are fixed (plan.md, Engine gaps), the plugin works around them: it calls
  `run_transients` for munit, runs the test jar without a manifest row, and checks the exit code itself.
