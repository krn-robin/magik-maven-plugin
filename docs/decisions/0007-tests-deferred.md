---
type: Decision
title: "0007 Tests deferred"
description: Version 1 delivers compile, package and dependency sync/check only; a munit test goal is designed for but not built.
tags: [decision, scope, testing]
timestamp: 2026-11-21T18:00:00+01:00
status: accepted
amended_by: 0015-tests-in-sibling-project.md
resource: ../plan.md
---

> Amended by [0015 Magik tests in a sibling project](0015-tests-in-sibling-project.md): tests live in a sibling `<module>_test` project.

# 0007 Tests deferred

## Context

SW tests usually live in a sibling `<module>_test` module and run with munit (`munit-1.jar`).
The engine's `generic_builder` deliberately skips `*_test` modules during discovery.

## Decision

Version 1 doesn't run Magik tests. The `magik-module` lifecycle leaves `test` free, so a future
`magik:test` goal (munit, forked JVM, Surefire-style XML reports) slots in without changing
user poms.

## Consequences

- The compile path gets solid first.
- Open for later: whether tests live in a sibling `_test` project or in a test directory inside
  the module. Note that staging must not rely on `generic_builder`'s `*_test` skip when we do
  build a test module.
