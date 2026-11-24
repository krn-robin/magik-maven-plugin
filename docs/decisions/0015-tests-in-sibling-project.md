---
type: Decision
title: "0015 Magik tests live in a sibling <module>_test project"
description: Accepted - Magik tests for a module live in a sibling <module>_test Maven project, following the Smallworld convention, so test modules stay loadable in a real Smallworld session. Amends the open point of 0007; the spike shows what the plugin must work around.
tags: [decision, testing, munit, layout, magik-test]
timestamp: 2026-11-24T16:00:00+01:00
status: accepted
amends: 0007-tests-deferred.md
resource: ../reports/2026-11-24-munit-test-spike.md
---

# 0015 Magik tests live in a sibling `<module>_test` project

## Context

[0007](0007-tests-deferred.md) deferred tests and left open whether tests sit in a sibling `<module>_test`
module or in a test directory inside the module. The munit spike
([report](../reports/2026-11-24-munit-test-spike.md)) answered the engine side: a sibling `_test` module is the
Smallworld convention, the munit examples use it, and its `module.def` (`requires <module> munit_base`, a `test`
stanza naming the test classes) is what munit itself expects.

## Decision

Magik tests for a module live in a sibling Maven project named `<module>_test`, with its own `pom.xml`, its
own `module.def` and `load_list.txt`, and the module under test as a Magik dependency. The `_test` module keeps
its Smallworld layout, so it stays loadable in a real Smallworld session.

The user decided this on 2026-11-24.

## Consequences

- The plugin must build a `*_test` module, which the engine's discovery skips. Compile goes through
  `generic_builder.module_source_files` (the `build_munit_jar` pattern), not `build_one`. See
  [0016](0016-magik-test-packaging.md).
- Test jars get no `module_manifest.txt` row, so `load_module` cannot load them. The test run calls the
  test module's transients directly.
- `ProductScanner` skips `*_test` modules when it converts a product ([architecture](../architecture.md#converting-an-existing-product)).
- Engine gaps found by the spike are listed in [plan.md](../plan.md#engine-gaps-candidate-tasks-not-filed).

## Findings from the spike

- `build_one("calc_test")` prints `unknown module` and exits 0. A test module cannot go through it.
- `module_source_files` plus `magik_compiler` compiles the test module with `majestik.jar` alone. munit is not
  needed on the compile classpath.
- `munit-1.jar` is not run by `Main` for a `-cp` jar: its transients must be started by hand with
  `run_transients(..., "magik.majestik.munit__")`.
- A plugin-shipped Magik listener on `mtest_result` prints one `RESULT` line per test and a `SUMMARY` line. The
  plugin parses these into Surefire-style XML. munit's own XML runner exits 0 even on failure, so it is the second choice.
